package com.ultrahacker.finora

import android.app.Application
import android.app.Activity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import com.ultrahacker.finora.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

class FinoraViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = FinoraDatabase.get(app).dao()
    private val cloud = FirebaseRepository(app, dao)
    private val subscriptions = SubscriptionManager(app)
    internal val subscriptionState = subscriptions.state
    val members = dao.members().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val accounts = dao.accounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions = dao.transactions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val budgets = dao.budgets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reminders = dao.reminders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val categories = dao.categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _authUser = MutableStateFlow<FirebaseUser?>(null)
    val authUser = _authUser.asStateFlow()
    private val _sessionReady = MutableStateFlow(false)
    val sessionReady = _sessionReady.asStateFlow()
    private val _isOwner = MutableStateFlow(false)
    val isOwner = _isOwner.asStateFlow()
    private val _households = MutableStateFlow<List<HouseholdSummary>>(emptyList())
    val households = _households.asStateFlow()
    private val _activeHouseholdId = MutableStateFlow("")
    val activeHouseholdId = _activeHouseholdId.asStateFlow()
    private val _pendingInvite = MutableStateFlow<InviteLink?>(null)
    val pendingInvite = _pendingInvite.asStateFlow()
    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _ready = MutableStateFlow(false)
    val ready = _ready.asStateFlow()

    init {
        viewModelScope.launch {
            dao.addCategories((incomeCategories.map { CategoryEntity(it, "Income") } + expenseCategories.map { CategoryEntity(it, "Expense") }))
            if (dao.members().first().isEmpty()) dao.addMember(MemberEntity(name = "You", relation = "Owner"))
            if (dao.accounts().first().isEmpty()) dao.addAccount(AccountEntity(name = "Cash", kind = "Cash"))
            _ready.value = true
            cloud.auth.currentUser?.let { user ->
                try {
                    cloud.connect(user)
                    _authUser.value = user
                    _sessionReady.value = true
                    _isOwner.value = cloud.isOwner()
                    refreshHouseholds(user)
                    watchPendingInvites(user)
                } catch (e: Exception) {
                    cloud.auth.signOut()
                    _message.value = authErrorMessage(e, "Cloud connection failed.")
                }
            }
        }
    }

    fun setPendingInvite(link: InviteLink?) { if (link != null) _pendingInvite.value = link }
    fun clearPendingInvite() { _pendingInvite.value = null }

    private suspend fun refreshHouseholds(user: FirebaseUser) {
        _households.value = cloud.listHouseholds(user)
        _activeHouseholdId.value = cloud.activeHouseholdId()
    }

    private fun watchPendingInvites(user: FirebaseUser) {
        cloud.watchPendingInvites(
            user,
            onChanged = { invite -> _pendingInvite.value = invite },
            onError = { error -> _message.value = "Invite inbox: $error" }
        )
    }

    fun switchHousehold(householdId: String) = viewModelScope.launch {
        _busy.value = true
        _message.value = ""
        try {
            val user = cloud.auth.currentUser ?: error("Sign in to switch households.")
            cloud.switchHousehold(user, householdId)
            refreshHouseholds(user)
            watchPendingInvites(user)
            _isOwner.value = cloud.isOwner()
            _message.value = "Household changed. Your other household data is still saved."
        } catch (e: Exception) {
            _message.value = e.localizedMessage ?: "Could not switch households."
        } finally { _busy.value = false }
    }

    fun signIn(email: String, password: String, phone: String = "") = authJob {
        val invite = _pendingInvite.value
        val foundInvite = cloud.signIn(email, password, invite, phone.takeIf { it.isNotBlank() })
        _authUser.value = cloud.auth.currentUser
        _pendingInvite.value = foundInvite
    }
    fun signInWithGoogle(idToken: String) = authJob {
        val foundInvite = cloud.signInWithGoogle(idToken, _pendingInvite.value)
        _authUser.value = cloud.auth.currentUser
        _pendingInvite.value = foundInvite
    }
    fun reportAuthError(message: String) { _message.value = message }
    fun register(name: String, phone: String, email: String, password: String) = authJob {
        cloud.register(name, phone, email, password, _pendingInvite.value)
        _authUser.value = cloud.auth.currentUser
        _pendingInvite.value = null
    }
    fun signOut() { cloud.stopSync(); cloud.auth.signOut(); _authUser.value = null; _sessionReady.value = false; _isOwner.value = false; _households.value = emptyList(); _activeHouseholdId.value = ""; _pendingInvite.value = null }
    fun buySubscription(activity: Activity, productId: String) = subscriptions.purchase(activity, productId)
    fun restoreSubscriptions() = subscriptions.refreshPurchases()

    fun acceptInvite(name: String, phone: String) = viewModelScope.launch {
        _busy.value = true; _message.value = ""
        try {
            val user = cloud.auth.currentUser ?: error("Sign in first.")
            val link = _pendingInvite.value ?: error("Invite link is missing.")
            cloud.acceptInvitation(user, link, name, phone)
            cloud.connect(user)
            refreshHouseholds(user)
            watchPendingInvites(user)
            _isOwner.value = cloud.isOwner()
            _sessionReady.value = true
            _pendingInvite.value = null
        } catch (e: Exception) { _message.value = e.localizedMessage ?: "Could not accept invite." }
        finally { _busy.value = false }
    }

    fun createInvite(name: String, email: String, phone: String, relation: String, onCreated: () -> Unit) = viewModelScope.launch {
        runCatching { cloud.createInvite(name, email, phone, relation) }
            .onSuccess { emailQueued ->
                onCreated()
                _message.value = if (emailQueued) "Invite saved in Finora; an email was queued. Actual delivery requires the Firebase Trigger Email extension and SMTP configuration."
                    else "Invite saved in Finora, but its email could not be queued. Check the deployed Firestore mail rules and email extension setup."
            }
            .onFailure { _message.value = it.message ?: "Could not create invite." }
    }

    private fun authJob(block: suspend () -> Unit) = viewModelScope.launch {
        _busy.value = true; _message.value = ""
        try {
            block()
            val user = cloud.auth.currentUser
            _authUser.value = user
            _isOwner.value = cloud.isOwner()
            if (user != null && cloud.hasActiveHousehold()) {
                refreshHouseholds(user)
                watchPendingInvites(user)
            }
            _sessionReady.value = user != null && (cloud.hasActiveHousehold() || _pendingInvite.value == null)
        } catch (e: Exception) {
            cloud.stopSync()
            cloud.auth.signOut()
            _authUser.value = null
            _sessionReady.value = false
            _isOwner.value = false
            _message.value = authErrorMessage(e, "Firebase sign-in failed.")
        } finally { _busy.value = false }
    }

    private fun authErrorMessage(error: Throwable, fallback: String): String {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is FirebaseFirestoreException && cause.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return "Google sign-in succeeded, but Firestore blocked household setup. Publish the latest firestore.rules to Firebase project finora-913377 (Firestore Database → Rules), then try again."
            }
            cause = cause.cause
        }
        return error.localizedMessage ?: fallback
    }

    private suspend fun dataJob(block: suspend () -> Unit) {
        try { block(); _message.value = "" } catch (e: Exception) { _message.value = e.localizedMessage ?: "Could not sync this change." }
    }

    fun saveTransaction(item: TransactionEntity, onSaved: (Boolean) -> Unit = {}) = viewModelScope.launch {
        var saved = false
        dataJob {
            val uid = cloud.auth.currentUser?.uid ?: error("Sign in before adding a transaction.")
            val member = dao.members().first().firstOrNull { it.authUid == uid }
                ?: error("Your family profile is still syncing. Please try again in a moment.")
            if (item.id != 0L && (item.createdByUid != uid || item.payerMemberId != member.id)) {
                error("You can edit only transactions you entered for yourself.")
            }
            val owned = item.copy(payerMemberId = member.id, createdByUid = uid)
            if (owned.id == 0L) { val created = owned.copy(id = newId()); dao.addTransaction(created); cloud.save(created) }
            else { dao.updateTransaction(owned); cloud.save(owned) }
            saved = true
        }
        onSaved(saved)
    }
    fun deleteTransaction(item: TransactionEntity) = viewModelScope.launch { dataJob {
        val uid = cloud.auth.currentUser?.uid ?: error("Sign in before deleting a transaction.")
        if (!cloud.isOwner()) {
            val memberId = dao.members().first().firstOrNull { it.authUid == uid }?.id
            if (item.createdByUid != uid || item.payerMemberId != memberId) error("You can delete only transactions you entered for yourself.")
        }
        cloud.delete("transactions", item.id)
        dao.deleteTransaction(item)
    } }
    fun updateMember(member: MemberEntity, name: String) = viewModelScope.launch { dataJob { val updated = member.copy(name = name.trim()); dao.updateMember(updated); cloud.save(updated) } }
    fun deleteMember(item: MemberEntity) = viewModelScope.launch { dataJob { cloud.deleteMember(item); dao.deleteMember(item) } }
    fun addAccount(name: String, kind: String, opening: Double) = viewModelScope.launch { dataJob {
        val item = AccountEntity(id = newId(), name = name.trim(), kind = kind, openingBalance = opening); dao.addAccount(item); cloud.save(item)
    } }
    fun deleteAccount(item: AccountEntity) = viewModelScope.launch { dataJob { dao.deleteAccount(item); cloud.delete("accounts", item.id) } }
    fun addBudget(category: String, amount: Double, month: String, memberId: Long) = viewModelScope.launch { dataJob {
        val item = BudgetEntity(id = newId(), category = category, amount = amount, month = month, memberId = memberId); dao.addBudget(item); cloud.save(item)
    } }
    fun deleteBudget(item: BudgetEntity) = viewModelScope.launch { dataJob { dao.deleteBudget(item); cloud.delete("budgets", item.id) } }
    fun addReminder(title: String, amount: Double, due: String, category: String, accountId: Long, repeat: String, transactionType: String) = viewModelScope.launch { dataJob {
        val item = ReminderEntity(id = newId(), title = title, amount = amount, dueDate = due, category = category, accountId = accountId, repeat = repeat, transactionType = transactionType); dao.addReminder(item); cloud.save(item)
    } }
    fun finishReminder(item: ReminderEntity) = viewModelScope.launch { dataJob {
        if (item.repeat == "Monthly" || item.repeat == "Yearly") {
            val date = runCatching { LocalDate.parse(item.dueDate) }.getOrDefault(LocalDate.now())
            val updated = item.copy(dueDate = (if (item.repeat == "Monthly") date.plusMonths(1) else date.plusYears(1)).toString())
            dao.updateReminder(updated); cloud.save(updated)
        } else { dao.deleteReminder(item); cloud.delete("reminders", item.id) }
    } }
    fun deleteReminder(item: ReminderEntity) = viewModelScope.launch { dataJob { dao.deleteReminder(item); cloud.delete("reminders", item.id) } }
    fun addCategory(name: String, type: String) = viewModelScope.launch { dataJob {
        val item = CategoryEntity(name.trim(), type); dao.addCategory(item); cloud.save(item)
    } }
    fun deleteAllHouseholdData() = viewModelScope.launch { dataJob { cloud.deleteHouseholdData() } }
    fun currentMonth() = YearMonth.now().toString()
    private fun newId(): Long = (java.util.UUID.randomUUID().mostSignificantBits and Long.MAX_VALUE).coerceAtLeast(1L)

    override fun onCleared() { cloud.stopSync(); subscriptions.close(); super.onCleared() }

    companion object {
        val incomeCategories = listOf("Salary", "Business", "Rent", "Interest", "Gift", "Other")
        val expenseCategories = listOf("Groceries", "Bills", "Rent", "Transport", "Health", "Education", "Dining", "Shopping", "EMI/Loan", "Entertainment", "Travel", "Other")
    }
}

fun formatInr(value: Double): String = "₹" + DecimalFormat("#,##,##0.##", DecimalFormatSymbols.getInstance(Locale("en", "IN"))).format(value)
fun dateLabel(iso: String): String = runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale("en", "IN"))) }.getOrDefault(iso)
fun splitMap(raw: String): Map<Long, Double> = raw.split(",").mapNotNull { part ->
    val bits = part.split(":"); if (bits.size == 2) runCatching { bits[0].toLong() to bits[1].toDouble() }.getOrNull() else null
}.toMap()
fun monthFor(iso: String) = runCatching { YearMonth.from(LocalDate.parse(iso)).toString() }.getOrDefault("")
fun accountBalances(accounts: List<AccountEntity>, txs: List<TransactionEntity>): Map<Long, Double> = accounts.associate { account ->
    var balance = account.openingBalance
    txs.forEach { t ->
        if (t.type == "Income" && t.accountId == account.id) balance += t.amount
        if (t.type == "Expense" && t.accountId == account.id) balance -= t.amount
        if (t.type == "Transfer") { if (t.accountId == account.id) balance -= t.amount; if (t.toAccountId == account.id) balance += t.amount }
    }
    account.id to balance
}
