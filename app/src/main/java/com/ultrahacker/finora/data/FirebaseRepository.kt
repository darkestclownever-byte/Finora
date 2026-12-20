package com.ultrahacker.finora.data

import android.content.Context
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.UUID

/** Firestore is the shared source of truth; Room remains the UI's offline-first cache. */
private const val FIRESTORE_DATABASE_ID = "ai-studio-android-promptfl-784d1c15-252b-4af0-9c97-94d14f96a053"

class FirebaseRepository(context: Context, private val dao: FinoraDao) {
    val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(FIRESTORE_DATABASE_ID)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.applicationContext.getSharedPreferences("finora_cloud", Context.MODE_PRIVATE)
    @Volatile private var householdId: String? = null
    @Volatile private var listeners: List<ListenerRegistration> = emptyList()
    private val defaultAccounts = listOf("Account", "UPI", "Credit Card", "Cash", "Wallet").map { AccountEntity(id = stableAccountId(it), name = it, kind = it) }

    fun isOwner(): Boolean = auth.currentUser?.uid != null && auth.currentUser?.uid == householdId

    fun stopSync() {
        listeners.forEach { it.remove() }
        listeners = emptyList()
        householdId = null
    }

    suspend fun signIn(email: String, password: String, invitation: InviteLink?, phone: String? = null): InviteLink? {
        val user = auth.signInWithEmailAndPassword(email.trim(), password).await().user ?: error("Login failed")
        if (invitation != null) {
            if (!user.isEmailVerified) {
                user.sendEmailVerification().await()
                error("We sent a verification email. Verify it, then sign in again to accept the invite in Finora.")
            }
            val profileRef = db.collection("users").document(user.uid)
            if (!profileRef.get().await().exists()) profileRef.set(mapOf("uid" to user.uid, "name" to user.displayName.orEmpty(), "email" to email.trim().lowercase(), "phone" to phone.orEmpty(), "householdId" to "")).await()
            stopSync()
            val oldUid = prefs.getString("boundUid", null)
            if (oldUid != user.uid) dao.clearHouseholdTables()
            return loadInvite(invitation)
        }
        val profile = db.collection("users").document(user.uid).get().await()
        val householdId = profile.getString("householdId").orEmpty()
        if (householdId.isBlank()) {
            val pending = findPendingInvite(user.email ?: email)
                ?: error("No household is linked to this account and no pending Finora invite was found.")
            if (!user.isEmailVerified) {
                user.sendEmailVerification().await()
                error("We sent a verification email. Verify it, then sign in again to accept the invite in Finora.")
            }
            if (!profile.exists()) {
                db.collection("users").document(user.uid).set(mapOf(
                    "uid" to user.uid, "name" to user.displayName.orEmpty(), "email" to (user.email ?: email).trim().lowercase(), "phone" to phone.orEmpty(), "householdId" to ""
                )).await()
            }
            stopSync()
            val oldUid = prefs.getString("boundUid", null)
            if (oldUid != user.uid) dao.clearHouseholdTables()
            return pending
        }
        connect(user)
        return null
    }

    private suspend fun findPendingInvite(email: String): InviteLink? {
        val normalizedEmail = email.trim().lowercase()
        if (normalizedEmail.isBlank()) return null
        val matches = db.collectionGroup("invites")
            .whereEqualTo("email", normalizedEmail)
            .whereEqualTo("status", "pending")
            .get().await().documents
        val invite = matches.firstOrNull() ?: return null
        val householdId = invite.reference.parent.parent?.id ?: return null
        return InviteLink(householdId, invite.id, invite.getString("name").orEmpty(), invite.getString("phone").orEmpty(), normalizedEmail, invite.getString("relation").orEmpty())
    }

    private suspend fun loadInvite(link: InviteLink): InviteLink {
        val snap = db.collection("households").document(link.householdId).collection("invites").document(link.inviteId).get().await()
        require(snap.exists() && snap.getString("status") == "pending") { "This Finora invitation is not pending." }
        return link.copy(
            inviteeName = snap.getString("name").orEmpty(),
            inviteePhone = snap.getString("phone").orEmpty(),
            invitedEmail = snap.getString("email").orEmpty(),
            relation = snap.getString("relation").orEmpty()
        )
    }

    suspend fun register(name: String, phone: String, email: String, password: String, invitation: InviteLink?) {
        require(name.isNotBlank() && phone.isNotBlank() && email.isNotBlank()) { "Name, mobile, and email are required." }
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user ?: error("Registration failed")
        val normalizedEmail = email.trim().lowercase()
        if (invitation != null) {
            db.collection("users").document(user.uid).set(mapOf(
                "uid" to user.uid, "name" to name.trim(), "email" to normalizedEmail, "phone" to phone.trim(), "householdId" to ""
            )).await()
            user.sendEmailVerification().await()
            auth.signOut()
            error("We sent a verification email. Verify it, then reopen the invite and sign in to accept.")
        } else {
            val pendingInvite = findPendingInvite(normalizedEmail)
            if (pendingInvite != null) {
                db.collection("users").document(user.uid).set(mapOf(
                    "uid" to user.uid, "name" to name.trim(), "email" to normalizedEmail, "phone" to phone.trim(), "householdId" to ""
                )).await()
                user.sendEmailVerification().await()
                auth.signOut()
                error("A Finora invite is waiting in the app. Verify this email, then sign in to accept it from your invitations.")
            }
            createHouseholdForOwner(user, name.trim(), phone.trim(), normalizedEmail)
        }
    }

    private suspend fun createHouseholdForOwner(user: FirebaseUser, name: String, phone: String, email: String) {
        val hid = user.uid
        val oldUid = prefs.getString("boundUid", null)
        if (oldUid != null && oldUid != user.uid) {
            dao.clearHouseholdTables()
            dao.addCategories((FinoraViewModelDefaults.income + FinoraViewModelDefaults.expenses).map { CategoryEntity(it.first, it.second) })
            dao.addMember(MemberEntity(name = name, relation = "Owner"))
            dao.addAccount(AccountEntity(name = "Cash", kind = "Cash"))
        }
        val userRef = db.collection("users").document(user.uid)
        val houseRef = db.collection("households").document(hid)
        db.runBatch { batch ->
            batch.set(userRef, mapOf("uid" to user.uid, "name" to name, "phone" to phone, "email" to email, "householdId" to hid, "createdAt" to System.currentTimeMillis()))
            batch.set(houseRef, mapOf("ownerUid" to user.uid, "createdAt" to System.currentTimeMillis(), "name" to "$name's household"))
            batch.set(houseRef.collection("access").document(user.uid), mapOf("uid" to user.uid, "role" to "owner", "email" to email))
        }.await()
        val currentMembers = dao.members().first()
        val owner = (currentMembers.firstOrNull() ?: MemberEntity(name = name)).copy(
            name = name, email = email, phone = phone, relation = "Owner", status = "Active", authUid = user.uid
        )
        dao.upsertMembers(listOf(owner.copy(id = if (owner.id == 0L) newId() else owner.id)))
        householdId = hid
        prefs.edit().putString("boundUid", user.uid).apply()
        ensureDefaultAccounts(hid)
        uploadLocalSnapshot(hid)
        attachListeners(hid)
    }

    suspend fun connect(user: FirebaseUser) {
        val profile = db.collection("users").document(user.uid).get().await()
        val hid = profile.getString("householdId").orEmpty()
        require(hid.isNotBlank()) { "No household is linked to this account. Open the household invite you received." }
        val oldUid = prefs.getString("boundUid", null)
        stopSync()
        if (oldUid != user.uid) dao.clearHouseholdTables()
        prefs.edit().putString("boundUid", user.uid).apply()
        householdId = hid
        ensureDefaultAccounts(hid)
        attachListeners(hid)
    }

    private suspend fun ensureDefaultAccounts(hid: String) {
        val collection = db.collection("households").document(hid).collection("accounts")
        val remote = collection.get().await().documents.associateBy { it.getString("name").orEmpty() to it.getString("kind").orEmpty() }
        val local = dao.accounts().first().associateBy { it.name to it.kind }
        val additions = defaultAccounts.map { preset ->
            remote[preset.name to preset.kind]?.toAccount() ?: local[preset.name to preset.kind] ?: preset
        }
        val missing = defaultAccounts.filter { (it.name to it.kind) !in remote }
        if (missing.isNotEmpty()) {
            val batch = db.batch()
            missing.forEach { preset ->
                val account = additions.first { it.name == preset.name && it.kind == preset.kind }
                batch.set(collection.document(account.id.toString()), account.toCloud())
            }
            batch.commit().await()
        }
        dao.upsertAccounts(additions)
    }

    suspend fun createInvite(name: String, email: String, phone: String, relation: String): String {
        val hid = householdId ?: error("Sign in before inviting a family member.")
        require(name.isNotBlank() && email.isNotBlank() && phone.isNotBlank() && relation.isNotBlank()) { "Name, email, mobile number, and relation are required." }
        val memberId = newId()
        val inviteRef = db.collection("households").document(hid).collection("invites").document()
        val invite = mapOf(
            "householdId" to hid, "memberId" to memberId, "name" to name.trim(), "email" to email.trim().lowercase(),
            "phone" to phone.trim(), "relation" to relation.trim(), "status" to "pending", "createdBy" to auth.currentUser?.uid.orEmpty(),
            "createdAt" to System.currentTimeMillis()
        )
        val member = MemberEntity(memberId, name.trim(), email = email.trim().lowercase(), phone = phone.trim(), relation = relation.trim(), status = "Invited", inviteId = inviteRef.id)
        db.runBatch { batch ->
            batch.set(inviteRef, invite)
            batch.set(db.collection("households").document(hid).collection("members").document(memberId.toString()), member.toCloud())
        }.await()
        dao.upsertMembers(listOf(member))
        return Uri.Builder().scheme("finora").authority("invite").appendPath(hid).appendPath(inviteRef.id).build().toString()
    }

    suspend fun acceptInvitation(user: FirebaseUser, link: InviteLink, nameOverride: String?, phoneOverride: String?) {
        require(user.isEmailVerified) { "Verify your email before accepting this family invite." }
        val inviteRef = db.collection("households").document(link.householdId).collection("invites").document(link.inviteId)
        val snap = inviteRef.get().await()
        require(snap.exists() && snap.getString("status") == "pending") { "This invite is invalid or has already been accepted." }
        val invitedEmail = snap.getString("email").orEmpty().lowercase()
        require(user.email?.lowercase() == invitedEmail) { "Sign in with the email address this invite was sent to." }
        val invitedPhone = snap.getString("phone").orEmpty().filter(Char::isDigit)
        if (!phoneOverride.isNullOrBlank()) require(phoneOverride.filter(Char::isDigit) == invitedPhone) { "Enter the mobile number used for this invite." }
        val hid = link.householdId
        val memberId = snap.getLong("memberId") ?: error("Invite profile is missing.")
        val memberRef = db.collection("households").document(hid).collection("members").document(memberId.toString())
        val profileRef = db.collection("users").document(user.uid)
        val accessRef = db.collection("households").document(hid).collection("access").document(user.uid)
        val acceptedName = nameOverride?.takeIf { it.isNotBlank() } ?: snap.getString("name").orEmpty()
        val acceptedPhone = phoneOverride?.takeIf { it.isNotBlank() } ?: snap.getString("phone").orEmpty()
        db.runBatch { batch ->
            batch.update(inviteRef, mapOf("status" to "accepted", "acceptedBy" to user.uid, "acceptedAt" to System.currentTimeMillis()))
            batch.set(profileRef, mapOf("uid" to user.uid, "name" to acceptedName, "phone" to acceptedPhone, "email" to invitedEmail, "householdId" to hid, "inviteId" to link.inviteId), com.google.firebase.firestore.SetOptions.merge())
            batch.set(accessRef, mapOf("uid" to user.uid, "role" to "member", "email" to invitedEmail, "inviteId" to link.inviteId, "householdId" to hid))
            batch.update(memberRef, mapOf("status" to "Active", "authUid" to user.uid, "name" to acceptedName, "phone" to acceptedPhone, "email" to invitedEmail))
        }.await()
        householdId = hid
    }

    suspend fun save(item: MemberEntity) = write("members", item.id, item.toCloud())
    suspend fun save(item: AccountEntity) = write("accounts", item.id, item.toCloud())
    suspend fun save(item: TransactionEntity) {
        val hid = householdId ?: return
        // Old local builds could store a device-only content URI. Never sync a private local path.
        val saved = if (item.receiptUri.startsWith("content://")) item.copy(receiptUri = "") else item
        if (saved != item) dao.updateTransaction(saved)
        db.collection("households").document(hid).collection("transactions").document(saved.id.toString()).set(saved.toCloud()).await()
    }
    suspend fun save(item: BudgetEntity) = write("budgets", item.id, item.toCloud())
    suspend fun save(item: ReminderEntity) = write("reminders", item.id, item.toCloud())
    suspend fun save(item: CategoryEntity) {
        val hid = householdId ?: return
        db.collection("households").document(hid).collection("categories").document(categoryDocumentId(item.name)).set(item.toCloud()).await()
    }
    suspend fun delete(collection: String, id: Long) = deleteDoc(collection, id.toString())
    suspend fun deleteMember(item: MemberEntity) {
        val hid = householdId ?: return
        val house = db.collection("households").document(hid)
        db.runBatch { batch ->
            batch.delete(house.collection("members").document(item.id.toString()))
            if (item.inviteId.isNotBlank()) batch.delete(house.collection("invites").document(item.inviteId))
            if (item.authUid.isNotBlank()) {
                batch.delete(house.collection("access").document(item.authUid))
                batch.update(db.collection("users").document(item.authUid), mapOf("householdId" to ""))
            }
        }.await()
    }
    suspend fun deleteCategory(name: String) = deleteDoc("categories", categoryDocumentId(name))

    private suspend fun write(collection: String, id: Long, data: Map<String, Any?>) {
        val hid = householdId ?: return
        db.collection("households").document(hid).collection(collection).document(id.toString()).set(data).await()
    }
    private suspend fun deleteDoc(collection: String, docId: String) {
        val hid = householdId ?: return
        db.collection("households").document(hid).collection(collection).document(docId).delete().await()
    }

    suspend fun deleteHouseholdData() {
        val hid = householdId ?: return
        val collections = listOf("transactions", "budgets", "reminders")
        for (collection in collections) {
            val docs = db.collection("households").document(hid).collection(collection).get().await().documents
            docs.chunked(400).forEach { chunk -> db.runBatch { batch -> chunk.forEach { batch.delete(it.reference) } }.await() }
        }
        dao.clearTransactions()
        dao.clearBudgets()
        dao.clearReminders()
    }

    private suspend fun uploadLocalSnapshot(hid: String) {
        val household = db.collection("households").document(hid)
        val batchDocs = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any?>>>()
        dao.members().first().forEach { batchDocs += household.collection("members").document(it.id.toString()) to it.toCloud() }
        dao.accounts().first().forEach { batchDocs += household.collection("accounts").document(it.id.toString()) to it.toCloud() }
        dao.transactions().first().forEach { batchDocs += household.collection("transactions").document(it.id.toString()) to it.toCloud() }
        dao.budgets().first().forEach { batchDocs += household.collection("budgets").document(it.id.toString()) to it.toCloud() }
        dao.reminders().first().forEach { batchDocs += household.collection("reminders").document(it.id.toString()) to it.toCloud() }
        dao.categories().first().forEach { batchDocs += household.collection("categories").document(categoryDocumentId(it.name)) to it.toCloud() }
        batchDocs.chunked(400).forEach { chunk -> db.runBatch { batch -> chunk.forEach { (ref, value) -> batch.set(ref, value) } }.await() }
    }

    private fun attachListeners(hid: String) {
        listeners.forEach { it.remove() }
        val house = db.collection("households").document(hid)
        listeners = listOf(
            house.collection("members").addSnapshotListener { snap, _ -> if (snap != null) scope.launch { dao.replaceMembers(snap.documents.map { it.toMember() }) } },
            house.collection("accounts").addSnapshotListener { snap, _ -> if (snap != null) scope.launch { dao.replaceAccounts(snap.documents.map { it.toAccount() }) } },
            house.collection("transactions").addSnapshotListener { snap, _ -> if (snap != null) scope.launch { dao.replaceTransactions(snap.documents.map { it.toTransaction() }) } },
            house.collection("budgets").addSnapshotListener { snap, _ -> if (snap != null) scope.launch { dao.replaceBudgets(snap.documents.map { it.toBudget() }) } },
            house.collection("reminders").addSnapshotListener { snap, _ -> if (snap != null) scope.launch { dao.replaceReminders(snap.documents.map { it.toReminder() }) } },
            house.collection("categories").addSnapshotListener { snap, _ -> if (snap != null) scope.launch { dao.replaceCategories(snap.documents.map { it.toCategory() }) } }
        )
    }

    suspend fun bootstrapExistingAccount(user: FirebaseUser, name: String, phone: String) {
        val doc = db.collection("users").document(user.uid).get().await()
        if (doc.exists() && doc.getString("householdId").orEmpty().isNotBlank()) { connect(user); return }
        createHouseholdForOwner(user, name, phone, user.email.orEmpty())
    }

    private suspend fun connectAfterAuth(user: FirebaseUser) = connect(user)

    private fun newId(): Long = (UUID.randomUUID().mostSignificantBits and Long.MAX_VALUE).coerceAtLeast(1L)

    private fun MemberEntity.toCloud() = mapOf("id" to id, "name" to name, "color" to color, "email" to email, "phone" to phone, "relation" to relation, "status" to status, "authUid" to authUid, "inviteId" to inviteId)
    private fun AccountEntity.toCloud() = mapOf("id" to id, "name" to name, "kind" to kind, "openingBalance" to openingBalance, "color" to color)
    private fun TransactionEntity.toCloud() = mapOf("id" to id, "amount" to amount, "date" to date, "type" to type, "category" to category, "accountId" to accountId, "toAccountId" to toAccountId, "description" to description, "payerMemberId" to payerMemberId, "beneficiarySplits" to beneficiarySplits, "scope" to scope, "splitMethod" to splitMethod, "note" to note, "tags" to tags, "receiptUri" to receiptUri, "createdByUid" to createdByUid)
    private fun BudgetEntity.toCloud() = mapOf("id" to id, "category" to category, "amount" to amount, "month" to month, "memberId" to memberId)
    private fun ReminderEntity.toCloud() = mapOf("id" to id, "title" to title, "amount" to amount, "dueDate" to dueDate, "category" to category, "accountId" to accountId, "repeat" to repeat, "transactionType" to transactionType, "completed" to completed)
    private fun CategoryEntity.toCloud() = mapOf("name" to name, "type" to type)
    private fun DocumentSnapshot.toMember() = MemberEntity(id = long("id"), name = getString("name").orEmpty(), color = long("color", 0xFF6B69D6), email = getString("email").orEmpty(), phone = getString("phone").orEmpty(), relation = getString("relation").orEmpty(), status = getString("status") ?: "Active", authUid = getString("authUid").orEmpty(), inviteId = getString("inviteId").orEmpty())
    private fun DocumentSnapshot.toAccount() = AccountEntity(id = long("id"), name = getString("name").orEmpty(), kind = getString("kind").orEmpty(), openingBalance = double("openingBalance"), color = long("color", 0xFF6B69D6))
    private fun DocumentSnapshot.toTransaction() = TransactionEntity(id = long("id"), amount = double("amount"), date = getString("date").orEmpty(), type = getString("type").orEmpty(), category = getString("category").orEmpty(), accountId = long("accountId"), toAccountId = long("toAccountId"), description = getString("description").orEmpty(), payerMemberId = long("payerMemberId"), beneficiarySplits = getString("beneficiarySplits").orEmpty(), scope = getString("scope") ?: "Personal", splitMethod = getString("splitMethod") ?: "Equal", note = getString("note").orEmpty(), tags = getString("tags").orEmpty(), receiptUri = getString("receiptUri").orEmpty(), createdByUid = getString("createdByUid").orEmpty())
    private fun DocumentSnapshot.toBudget() = BudgetEntity(id = long("id"), category = getString("category").orEmpty(), amount = double("amount"), month = getString("month").orEmpty(), memberId = long("memberId"))
    private fun DocumentSnapshot.toReminder() = ReminderEntity(id = long("id"), title = getString("title").orEmpty(), amount = double("amount"), dueDate = getString("dueDate").orEmpty(), category = getString("category").orEmpty(), accountId = long("accountId"), repeat = getString("repeat") ?: "Never", transactionType = getString("transactionType") ?: "Expense", completed = getBoolean("completed") ?: false)
    private fun DocumentSnapshot.toCategory() = CategoryEntity(name = getString("name") ?: id, type = getString("type").orEmpty())
    private fun DocumentSnapshot.long(key: String, default: Long = 0L) = getLong(key) ?: default
    private fun DocumentSnapshot.double(key: String) = getDouble(key) ?: getLong(key)?.toDouble() ?: 0.0
}

private fun categoryDocumentId(name: String): String {
    val bytes = name.toByteArray(Charsets.UTF_8)
    val reserved = name.startsWith("__") && name.endsWith("__")
    val isValid = name.isNotEmpty() && '/' !in name && name != "." && name != ".." && !reserved && bytes.size <= 1500
    if (isValid) return name
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    return "category_$digest"
}

private fun stableAccountId(name: String): Long =
    (UUID.nameUUIDFromBytes("finora-default-account:$name".toByteArray()).leastSignificantBits and Long.MAX_VALUE).coerceAtLeast(1L)

data class InviteLink(
    val householdId: String,
    val inviteId: String,
    val inviteeName: String = "",
    val inviteePhone: String = "",
    val invitedEmail: String = "",
    val relation: String = ""
) {
    companion object { fun parse(uri: Uri?): InviteLink? = uri?.takeIf { it.scheme == "finora" && it.host == "invite" }?.pathSegments?.takeIf { it.size == 2 }?.let { InviteLink(it[0], it[1]) } }
}

private object FinoraViewModelDefaults {
    val income = listOf("Salary", "Business", "Rent", "Interest", "Gift", "Other").map { it to "Income" }
    val expenses = listOf("Groceries", "Bills", "Rent", "Transport", "Health", "Education", "Dining", "Shopping", "EMI/Loan", "Entertainment", "Travel", "Other").map { it to "Expense" }
}
