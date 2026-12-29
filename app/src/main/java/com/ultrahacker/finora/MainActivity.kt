package com.ultrahacker.finora

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.ultrahacker.finora.data.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Ink = Color(0xFF17362E)
private val Muted = Color(0xFF788A80)
private val Jade = Color(0xFF145746)
private val CanvasBg = Color(0xFFF4F1E8)
private val Green = Color(0xFF25805E)
private val Red = Color(0xFFB7584D)
private val Gold = Color(0xFFC5A365)
private val PaleGold = Color(0xFFF3E9D4)
private val CardSurface = Color(0xFFFFFEFA)
private val DeepGreen = Color(0xFF0C3028)

internal val FinoraLightColors = lightColorScheme(
    primary = Jade,
    onPrimary = Color.White,
    secondary = Gold,
    onSecondary = DeepGreen,
    tertiary = Green,
    background = CanvasBg,
    onBackground = Ink,
    surface = CardSurface,
    onSurface = Ink,
    error = Red
)

class MainActivity : ComponentActivity() {
    private val vm: FinoraViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this)
        vm.setPendingInvite(InviteLink.parse(intent?.data))
        setContent { FinoraApp(vm) }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.setPendingInvite(InviteLink.parse(intent.data))
    }
    override fun onResume() {
        super.onResume()
        vm.restoreSubscriptions()
    }
}

@Composable
private fun FinoraApp(vm: FinoraViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val authScope = rememberCoroutineScope()
    var googleBusy by remember { mutableStateOf(false) }
    val authUser by vm.authUser.collectAsStateWithLifecycle()
    val sessionReady by vm.sessionReady.collectAsStateWithLifecycle()
    val pendingInvite by vm.pendingInvite.collectAsStateWithLifecycle()
    val authMessage by vm.message.collectAsStateWithLifecycle()
    val authBusy by vm.busy.collectAsStateWithLifecycle()
    val isOwner by vm.isOwner.collectAsStateWithLifecycle()
    val households by vm.households.collectAsStateWithLifecycle()
    val activeHouseholdId by vm.activeHouseholdId.collectAsStateWithLifecycle()
    val subscriptionState by vm.subscriptionState.collectAsStateWithLifecycle()
    var showPurchase by remember { mutableStateOf(false) }
    var reportAdLoading by remember { mutableStateOf(false) }
    var showReportAdPrompt by remember { mutableStateOf(false) }
    var showReports by remember { mutableStateOf(false) }
    if (authUser == null || !sessionReady) {
        MaterialTheme(colorScheme = FinoraLightColors) {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                AuthScreen(
                    pendingInvite, authMessage, authBusy || googleBusy,
                    onLogin = vm::signIn,
                    onRegister = vm::register,
                    onGoogleSignIn = {
                        googleBusy = true
                        authScope.launch {
                            try {
                                // This is an explicit Google sign-in button, so use the dedicated
                                // sign-in option rather than the account-selection/returning-user option.
                                val googleOption = GetSignInWithGoogleOption.Builder(
                                    context.getString(R.string.default_web_client_id)
                                ).build()
                                val request = GetCredentialRequest.Builder()
                                    .addCredentialOption(googleOption)
                                    .build()
                                val result = CredentialManager.create(context).getCredential(context, request)
                                val credential = result.credential
                                require(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                    "Google sign-in returned an unsupported credential."
                                }
                                vm.signInWithGoogle(GoogleIdTokenCredential.createFrom(credential.data).idToken)
                            } catch (error: Exception) {
                                vm.reportAuthError(error.localizedMessage ?: "Google sign-in could not be completed.")
                            } finally {
                                googleBusy = false
                            }
                        }
                    }
                )
                if (pendingInvite != null && authUser != null) {
                    AcceptInviteDialog(member = null, invite = pendingInvite, onDismiss = { vm.clearPendingInvite(); vm.signOut() }, onAccept = vm::acceptInvite, busy = authBusy, message = authMessage)
                }
            }
        }
        return
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val requestReports: () -> Unit = {
        if (subscriptionState.adsRemoved) showReports = true
        else showReportAdPrompt = true
    }
    val watchReportAd: () -> Unit = {
        val host = activity
        if (host == null) {
            authScope.launch { snackbarHostState.showSnackbar("Could not open the rewarded ad. Please try again.") }
        } else if (!reportAdLoading) {
            reportAdLoading = true
            showTestRewardedAd(
                host,
                onRewarded = { reportAdLoading = false; showReportAdPrompt = false; showReports = true },
                onUnavailable = { reason ->
                    reportAdLoading = false
                    authScope.launch { snackbarHostState.showSnackbar(reason) }
                }
            )
        }
    }
    LaunchedEffect(authMessage) { if (authMessage.isNotBlank()) snackbarHostState.showSnackbar(authMessage) }
    var pendingCsv by remember { mutableStateOf("") }
    val csvDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(pendingCsv) } } }
    val txs by vm.transactions.collectAsStateWithLifecycle(); val members by vm.members.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle(); val budgets by vm.budgets.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle(); val categories by vm.categories.collectAsStateWithLifecycle()
    val currentMember = members.firstOrNull { it.authUid == authUser?.uid }
    val ready by vm.ready.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf("Dashboard") }; var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedMember by remember { mutableStateOf(0L) }; var query by remember { mutableStateOf("") }; var filterType by remember { mutableStateOf("All") }
    var showTx by remember { mutableStateOf(false) }; var editTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var showMember by remember { mutableStateOf(false) }; var showAccount by remember { mutableStateOf(false) }; var showDeleteData by remember { mutableStateOf(false) }; var showBudget by remember { mutableStateOf(false) }; var showReminder by remember { mutableStateOf(false) }; var showCategory by remember { mutableStateOf(false) }
    var deleteTx by remember { mutableStateOf<TransactionEntity?>(null) }; var pendingReminder by remember { mutableStateOf<ReminderEntity?>(null) }; var hindi by remember { mutableStateOf(context.getSharedPreferences("finora_settings", 0).getBoolean("hindi", false)) }
    val monthKey = month.toString()
    val monthTx = txs.filter { monthFor(it.date) == monthKey && (selectedMember == 0L || it.payerMemberId == selectedMember || splitMap(it.beneficiarySplits).containsKey(selectedMember)) }
    val monthIncome = monthTx.filter { it.type == "Income" }.sumOf { it.amount }
    val monthExpense = monthTx.filter { it.type == "Expense" }.sumOf { tx -> if (selectedMember == 0L) tx.amount else splitMap(tx.beneficiarySplits)[selectedMember] ?: if (tx.beneficiarySplits.isBlank() && tx.payerMemberId == selectedMember) tx.amount else 0.0 }
    val monthBudgets = budgets.filter { it.month == monthKey && (it.memberId == 0L || selectedMember == 0L || it.memberId == selectedMember) }
    val budgetTotal = monthBudgets.sumOf { it.amount }
    val remaining = budgetTotal - monthExpense
    val filtered = txs.filter { (selectedMember == 0L || it.payerMemberId == selectedMember || splitMap(it.beneficiarySplits).containsKey(selectedMember)) &&
            (filterType == "All" || it.type == filterType) && (query.isBlank() || listOf(it.description,it.category,it.note,it.tags).any { s -> s.contains(query, true) }) }.sortedByDescending { it.date }

    MaterialTheme(colorScheme = FinoraLightColors) {
        Scaffold(containerColor = CanvasBg, snackbarHost = { SnackbarHost(snackbarHostState) }, bottomBar = {
            Column(Modifier.fillMaxWidth().background(Color.White)) {
                if (!subscriptionState.adsRemoved) FinoraTestBanner()
                NavigationBar(containerColor = DeepGreen, contentColor = Color.White, tonalElevation = 0.dp) {
                listOf("Dashboard" to Icons.Default.Home, "Transactions" to Icons.Default.ReceiptLong, "Budgets" to Icons.Default.PieChart, "Family" to Icons.Default.Groups, "Settings" to Icons.Default.Settings).forEach { (label, icon) ->
                    NavigationBarItem(
                        selected = tab == label,
                        onClick = { tab = label },
                        icon = { Icon(icon, null) },
                        label = { Text(if (hindi) hindiLabel(label) else label, fontSize = 10.sp, letterSpacing = .3.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Gold,
                            unselectedIconColor = Color(0xFF9CB0A4),
                            indicatorColor = Color(0xFF21463A),
                            selectedTextColor = Color.White,
                            unselectedTextColor = Color(0xFF9CB0A4)
                        )
                    )
                }
                }
            }
        }, floatingActionButton = {
            if (tab == "Dashboard" || tab == "Transactions") ExtendedFloatingActionButton(onClick = { editTx = null; showTx = true }, containerColor = Gold, contentColor = DeepGreen, shape = RoundedCornerShape(18.dp), elevation = FloatingActionButtonDefaults.elevation(6.dp), icon = { Icon(Icons.Default.Add, null) }, text = { Text(if (hindi) "जोड़ें" else "Add transaction", fontWeight = FontWeight.Bold) })
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!ready) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Jade) }
                else when (tab) {
                    "Dashboard" -> DashboardScreen(month, { month = month.plusMonths(1) }, { month = month.minusMonths(1) }, members, selectedMember, { selectedMember = it }, monthTx, monthIncome, monthExpense, remaining, budgetTotal, accounts, txs, reminders, onTransaction = { tx -> if(tx.createdByUid==authUser?.uid) { editTx = tx; showTx = true } }, onReminders = { showReminder = true }, onRecordReminder = { reminder -> pendingReminder=reminder; editTx = TransactionEntity(amount=reminder.amount,date=reminder.dueDate,type=reminder.transactionType,category=reminder.category,accountId=reminder.accountId,description=reminder.title,payerMemberId=members.firstOrNull()?.id?:0L); showTx=true }, onReports = requestReports, hindi = hindi)
                    "Transactions" -> TransactionsScreen(filtered, accounts, members, isOwner, authUser?.uid.orEmpty(), categories.map { it.name }.distinct(), query, { query = it }, filterType, { filterType = it }, { editTx = it; showTx = true }, { deleteTx = it }, hindi)
                    "Budgets" -> BudgetsScreen(month, budgets, txs, members, isOwner, onAdd = { showBudget = true }, onDelete = { vm.deleteBudget(it) }, hindi = hindi)
                    "Family" -> FamilyScreen(members, txs, isOwner, { showMember = true }, { member -> deleteMemberConfirm(member, vm) }, { member, name -> vm.updateMember(member, name) }, hindi)
                    else -> SettingsScreen(accounts, categories, hindi, isOwner, households, activeHouseholdId, vm::switchHousehold, { hindi = it; context.getSharedPreferences("finora_settings", 0).edit().putBoolean("hindi", it).apply() }, { showAccount = true }, { showCategory = true }, requestReports, txs, members, { vm.deleteAccount(it) }, { showDeleteData = true }, { vm.signOut() }, subscriptionState.adsRemoved, subscriptionState.manualAdFree, subscriptionState.manualAdFreeExpiresAtMillis, { showPurchase = true })
                }
            }
        }
        if (showTx) TransactionDialog(editTx, accounts, members, currentMember, categories, onDismiss = { showTx = false; pendingReminder = null }, onSave = { item ->
            vm.saveTransaction(item) { saved ->
                if (saved && !subscriptionState.adsRemoved) activity?.let(::showTestInterstitial)
            }
            pendingReminder?.let(vm::finishReminder)
            pendingReminder = null
            showTx = false
        }, hindi = hindi)
        if (showMember) InviteMemberDialog(onDismiss = { showMember = false }, onSend = { name, email, phone, relation ->
            vm.createInvite(name, email, phone, relation) {
                showMember = false
            }
        })
        if (showAccount) AccountDialog(onDismiss = { showAccount = false }, onSave = { n,k,b -> vm.addAccount(n,k,b); showAccount = false }, hindi = hindi)
        if (showBudget) BudgetDialog(month, members, categories, onDismiss = { showBudget = false }, onSave = { c,a,m -> vm.addBudget(c,a,monthKey,m); showBudget = false }, hindi = hindi)
        if (showReminder) ReminderDialog(accounts, categories, onDismiss = { showReminder = false }, onSave = { title,amount,date,cat,account,repeat,reminderType -> vm.addReminder(title,amount,date,cat,account,repeat,reminderType); showReminder = false }, hindi = hindi)
        if (showCategory) CategoryDialog(onDismiss = { showCategory = false }, onSave = { n,t -> vm.addCategory(n,t); showCategory = false }, hindi = hindi)
        if (showReportAdPrompt && !subscriptionState.adsRemoved) AlertDialog(
            onDismissRequest = { if (!reportAdLoading) showReportAdPrompt = false },
            title = { Text("Unlock this report") },
            text = { Text("Watch one rewarded ad to view this report once. You will need to watch another ad the next time you open reports.") },
            confirmButton = {
                TextButton(onClick = watchReportAd, enabled = !reportAdLoading) {
                    if (reportAdLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Watch ad")
                }
            },
            dismissButton = { TextButton(onClick = { showReportAdPrompt = false }, enabled = !reportAdLoading) { Text("Not now") } }
        )
        if (showReports) ReportDialog(txs, members, accounts, onDismiss = { showReports = false }, onExport = { csv -> pendingCsv = csv; csvDocument.launch("finora-transactions.csv") }, hindi = hindi)
        if (showPurchase) PurchaseDialog(
            state = subscriptionState,
            onDismiss = { showPurchase = false },
            onPurchase = { productId -> activity?.let { vm.buySubscription(it, productId) } },
            onRestore = vm::restoreSubscriptions
        )
        pendingInvite?.let { invite ->
            AcceptInviteDialog(member = members.firstOrNull { it.inviteId == invite.inviteId }, invite = invite, onDismiss = { vm.clearPendingInvite() }, onAccept = vm::acceptInvite, busy = authBusy, message = authMessage)
        }
        deleteTx?.let { item -> AlertDialog(onDismissRequest = { deleteTx = null }, title = { Text("Delete transaction?") }, text = { Text("This transaction will be removed from your household and synced devices.") }, confirmButton = { TextButton(onClick = { vm.deleteTransaction(item); deleteTx = null }) { Text("Delete", color = Red) } }, dismissButton = { TextButton(onClick = { deleteTx = null }) { Text("Cancel") } }) }
        if (showDeleteData) AlertDialog(onDismissRequest={showDeleteData=false},title={Text("Delete household financial activity?")},text={Text("This permanently removes transactions, budgets and reminders from the household. Accounts, family profiles and categories will remain.")},confirmButton={TextButton(onClick={vm.deleteAllHouseholdData();showDeleteData=false}){Text("Delete activity",color=Red)}},dismissButton={TextButton(onClick={showDeleteData=false}){Text("Cancel")}})
    }
}

@Composable
private fun PurchaseDialog(
    state: SubscriptionUiState,
    onDismiss: () -> Unit,
    onPurchase: (String) -> Unit,
    onRestore: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Finora Plus", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Choose a subscription to remove ads and unlock reports without watching ads.", fontSize = 13.sp)
                if (state.manualAdFree) {
                    val expiry = state.manualAdFreeExpiresAtMillis?.let {
                        " · Until ${java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))}"
                    } ?: " · No expiry"
                    Text("Manual ad-free access is active$expiry.", color = Jade, fontWeight = FontWeight.SemiBold)
                } else if (state.adsRemoved) {
                    Text("Your Google Play subscription is active. Ads are removed.", color = Jade, fontWeight = FontWeight.SemiBold)
                }
                if (state.loading && state.plans.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Loading plans from Google Play…", fontSize = 12.sp)
                    }
                }
                state.plans.sortedBy { it.productId }.forEach { plan ->
                    OutlinedButton(
                        onClick = { onPurchase(plan.productId) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Gold.copy(alpha = .7f))
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text("${plan.periodLabel} — ${plan.formattedPrice}", fontWeight = FontWeight.Bold)
                            Text(if (plan.periodLabel == "Monthly") "Billed monthly" else "Billed yearly", fontSize = 11.sp, color = Muted)
                        }
                    }
                }
                if (state.plans.isEmpty() && !state.loading) {
                    Text("Monthly and yearly plans will appear here after they are created and activated in Google Play Console.", fontSize = 12.sp, color = Muted)
                }
                Text("Subscriptions renew automatically until canceled in Google Play. The price and billing period are shown above before purchase.", fontSize = 11.sp, color = Muted)
                if (state.message.isNotBlank()) Text(state.message, fontSize = 11.sp, color = if (state.adsRemoved) Jade else MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = onRestore) { Text("Restore purchases") } }
    )
}

private const val ADMOB_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
private const val ADMOB_TEST_INTERSTITIAL_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"
private const val ADMOB_BANNER_UNIT_ID = "ca-app-pub-4941779597688921/4452628040"
private const val ADMOB_INTERSTITIAL_UNIT_ID = "ca-app-pub-4941779597688921/1634893012"
private const val ADMOB_TEST_REWARDED_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
private const val ADMOB_REWARDED_UNIT_ID = "ca-app-pub-4941779597688921/5963986425"

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

private fun showTestInterstitial(activity: Activity) {
    InterstitialAd.load(
        activity,
        if (BuildConfig.DEBUG) ADMOB_TEST_INTERSTITIAL_UNIT_ID else ADMOB_INTERSTITIAL_UNIT_ID,
        AdRequest.Builder().build(),
        object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) { ad.show(activity) }
            override fun onAdFailedToLoad(error: LoadAdError) = Unit
        }
    )
}

private fun showTestRewardedAd(activity: Activity, onRewarded: () -> Unit, onUnavailable: (String) -> Unit) {
    RewardedAd.load(
        activity,
        if (BuildConfig.DEBUG) ADMOB_TEST_REWARDED_UNIT_ID else ADMOB_REWARDED_UNIT_ID,
        AdRequest.Builder().build(),
        object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                var earnedReward = false
                var failureReported = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() {
                        if (!earnedReward && !failureReported) onUnavailable("Watch the full ad to unlock the report.")
                    }
                    override fun onAdFailedToShowFullScreenContent(error: AdError) {
                        failureReported = true
                        onUnavailable("Rewarded ad could not be shown. Please try again.")
                    }
                }
                ad.show(activity) {
                    earnedReward = true
                    onRewarded()
                }
            }
            override fun onAdFailedToLoad(error: LoadAdError) {
                onUnavailable("Rewarded ad is unavailable right now. Please try again.")
            }
        }
    )
}

@Composable
private fun FinoraTestBanner() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val adView = remember(context) {
        AdView(context).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = if (BuildConfig.DEBUG) ADMOB_TEST_BANNER_UNIT_ID else ADMOB_BANNER_UNIT_ID
        }
    }
    DisposableEffect(adView) {
        adView.loadAd(AdRequest.Builder().build())
        onDispose { adView.destroy() }
    }
    Box(Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.Center) {
        AndroidView(factory = { adView }, modifier = Modifier.width(320.dp).height(50.dp))
    }
}

@Composable
private fun DashboardScreen(month: YearMonth, next: () -> Unit, prev: () -> Unit, members: List<MemberEntity>, selected: Long, onMember: (Long) -> Unit, txs: List<TransactionEntity>, income: Double, expense: Double, remaining: Double, budget: Double, accounts: List<AccountEntity>, allTx: List<TransactionEntity>, reminders: List<ReminderEntity>, onTransaction: (TransactionEntity) -> Unit, onReminders: () -> Unit, onRecordReminder: (ReminderEntity) -> Unit, onReports: () -> Unit, hindi: Boolean) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(15.dp), color = DeepGreen, border = BorderStroke(1.dp, Gold.copy(alpha = .6f)), modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("F", color = Gold, fontFamily = FontFamily.Serif, fontSize = 29.sp, fontWeight = FontWeight.Bold) }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("FINORA", fontSize = 22.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp, color = Ink)
                    Text(if (hindi) "परिवार की संपत्ति, संवारकर" else "PRIVATE FAMILY FINANCE", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                }
                Surface(shape = CircleShape, color = PaleGold) {
                    IconButton(onClick = onReports) { Icon(Icons.Default.Assessment, "Reports", tint = Jade) }
                }
            }
        }
        item { MonthPicker(month, prev, next) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = selected == 0L, onClick = { onMember(0) }, label = { Text(if (hindi) "पूरा परिवार" else "Everyone") }); members.forEach { FilterChip(selected = selected == it.id, onClick = { onMember(it.id) }, label = { Text(it.name) }) } } }
        item { CashFlowHero(income, expense, budget, remaining, month) }
        if (allTx.isEmpty()) item { EmptyCard(if(hindi)"अपनी शुरुआत करें" else "Your household starts here",if(hindi)"पहली आय या खर्च जोड़ें। कोई डेमो वित्तीय डेटा नहीं है।" else "Add your first income or expense. Finora contains no demo financial data.",Icons.Default.Add) }
        else item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(if(hindi)"आय" else "Income", formatInr(income), Icons.Default.ArrowDownward, Green, Modifier.weight(1f))
            MetricCard(if(hindi)"खर्च" else "Expenses", formatInr(expense), Icons.Default.ArrowUpward, Red, Modifier.weight(1f))
        } }
        item { SectionHeader(if(hindi)"श्रेणी के अनुसार खर्च" else "Spending by category", if (txs.any { it.type == "Expense" }) if(hindi)"इस महीने" else "This month" else "") }
        item { val cats = txs.filter { it.type == "Expense" }.groupBy { it.category }.mapValues { e -> e.value.sumOf { tx -> if(selected==0L) tx.amount else splitMap(tx.beneficiarySplits)[selected] ?: if(tx.beneficiarySplits.isBlank()&&tx.payerMemberId==selected)tx.amount else 0.0 } }.toList().sortedByDescending { it.second }
            if (cats.isEmpty()) EmptyCard("No expenses yet", "Add an expense to see where your money goes.", Icons.Default.DonutLarge)
            else Card(shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) { cats.take(5).forEachIndexed { i, (name, value) -> CategoryBar(name, value, expense, chartColors[i % chartColors.size]) }; if (cats.size > 5) Text("+ ${cats.size-5} more categories", color = Muted, fontSize = 12.sp) } }
        }
        item { TrendCard(month, allTx) }
        item { SectionHeader(if(hindi)"साझा और व्यक्तिगत खर्च" else "Shared vs personal", "") }
        item { if(allTx.isEmpty()) EmptyCard("No spending to compare","Shared and personal totals appear once expenses are recorded.",Icons.Default.Groups) else { val shared = txs.filter { it.type == "Expense" && it.scope == "Shared" }.sumOf { tx -> if(selected==0L)tx.amount else splitMap(tx.beneficiarySplits)[selected]?:0.0 }; val personal = txs.filter { it.type == "Expense" && it.scope != "Shared" }.sumOf { tx -> if(selected==0L)tx.amount else splitMap(tx.beneficiarySplits)[selected]?:if(tx.payerMemberId==selected)tx.amount else 0.0 }
            Card(shape=RoundedCornerShape(20.dp)){Row(Modifier.fillMaxWidth().padding(17.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){Column(Modifier.weight(1f)){Text("Shared",color=Muted,fontSize=11.sp);Text(formatInr(shared),fontWeight=FontWeight.Bold,fontSize=17.sp)};Column(Modifier.weight(1f)){Text("Personal",color=Muted,fontSize=11.sp);Text(formatInr(personal),fontWeight=FontWeight.Bold,fontSize=17.sp)}}}
        } }
        item { SectionHeader("Family spending", "") }
        item { val byMember = members.filter { selected == 0L || it.id == selected }.map { member -> member to txs.filter { it.type == "Expense" }.sumOf { splitMap(it.beneficiarySplits)[member.id] ?: if (it.beneficiarySplits.isBlank() && it.payerMemberId == member.id) it.amount else 0.0 } }.filter { it.second > 0 }
            if (byMember.isEmpty()) EmptyCard("No member spending yet", "Beneficiary splits appear here after expenses are recorded.", Icons.Default.Groups)
            else Card(shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { byMember.forEach { (m,v) -> Row(verticalAlignment = Alignment.CenterVertically) { Avatar(m.name, Color(m.color)); Text(m.name, Modifier.weight(1f).padding(start=10.dp), fontWeight = FontWeight.Medium); Text(formatInr(v), fontWeight = FontWeight.SemiBold) } } } }
        }
        item { SectionHeader("Recent transactions", "") }
        if (txs.isEmpty()) item { EmptyCard("A fresh start", "Your transactions will show up here once you add them. No demo data included.", Icons.Default.ReceiptLong) }
        else items(txs.sortedByDescending { it.date }.take(5), key = { "recent${it.id}" }) { TxRow(it, accounts, members, onClick = { onTransaction(it) }) }
        item { Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f)){SectionHeader("Upcoming reminders", "")};TextButton(onClick=onReminders){Text("+ Add")}} }
        val due = reminders.filter { !it.completed && it.dueDate >= LocalDate.now().toString() }.take(3)
        if (due.isEmpty()) item { Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { onReminders() }) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.NotificationsNone, null, tint = Jade); Text("No upcoming reminders", Modifier.weight(1f).padding(start=10.dp), color = Muted); TextButton(onClick = onReminders) { Text("Add") } } } }
        else items(due, key = { "rem${it.id}" }) { ReminderRow(it, onRecord = { onRecordReminder(it) }) }
    }
}

private val chartColors = listOf(Green, Gold, Color(0xFF6F9A8B), Color(0xFFBD765F), Color(0xFF8A9C75))

@Composable private fun CashFlowHero(income: Double, expense: Double, budget: Double, remaining: Double, month: YearMonth) {
    val net = income - expense
    val progress = if (budget > 0) (expense / budget).coerceIn(0.0, 1.0).toFloat() else 0f
    Card(
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, Gold.copy(alpha = .5f)),
        colors = CardDefaults.cardColors(containerColor = DeepGreen),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
    ) {
        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF174C3D), DeepGreen, Color(0xFF09271F)))) ) {
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width * 1.02f, size.height * .05f)
                drawCircle(Gold.copy(alpha = .16f), radius = size.minDimension * .43f, center = center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                drawCircle(Gold.copy(alpha = .09f), radius = size.minDimension * .32f, center = center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                drawCircle(Color.White.copy(alpha = .035f), radius = size.minDimension * .22f, center = center)
            }
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("MONTHLY POSITION", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
                    }
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = .10f), border = BorderStroke(1.dp, Gold.copy(alpha = .35f))) {
                        Icon(Icons.Default.AccountBalance, null, tint = Gold, modifier = Modifier.padding(10.dp).size(19.dp))
                    }
                }
                Text(formatInr(net), color = Color.White, fontFamily = FontFamily.Serif, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Column {
                        Text("INCOME", color = Color.White.copy(alpha = .60f), fontSize = 9.sp, letterSpacing = 1.2.sp)
                        Text(formatInr(income), color = Color(0xFFC4E3D2), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column {
                        Text("OUTGOING", color = Color.White.copy(alpha = .60f), fontSize = 9.sp, letterSpacing = 1.2.sp)
                        Text(formatInr(expense), color = Color(0xFFE8B7A9), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (income > 0) Column {
                        Text("SAVED", color = Color.White.copy(alpha = .60f), fontSize = 9.sp, letterSpacing = 1.2.sp)
                        Text("${((net / income) * 100).toInt()}%", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = .14f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Budget remaining", color = Color.White.copy(alpha = .72f), fontSize = 11.sp)
                    Text(if (budget > 0) formatInr(remaining) else "No budget set", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
                if (budget > 0) LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = if (expense > budget) Color(0xFFE7A18D) else Gold,
                    trackColor = Color.White.copy(alpha = .14f)
                )
            }
        }
    }
}

@Composable private fun MonthPicker(month: YearMonth, prev: () -> Unit, next: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Gold.copy(alpha = .28f)), colors = CardDefaults.cardColors(containerColor = CardSurface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = prev) { Icon(Icons.Default.ChevronLeft, null, tint = Jade) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, fontSize = 16.sp)
                Text("FINANCIAL YEAR ${if (month.monthValue >= 4) month.year else month.year-1}–${(if (month.monthValue >= 4) month.year else month.year-1)+1}", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
            }
            IconButton(onClick = next) { Icon(Icons.Default.ChevronRight, null, tint = Jade) }
        }
    }
}

@Composable private fun MetricCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(21.dp), border = BorderStroke(1.dp, Gold.copy(alpha = .22f)), colors = CardDefaults.cardColors(containerColor = CardSurface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = tint.copy(alpha = .11f), modifier = Modifier.size(39.dp)) { Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp)) } }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(title.uppercase(), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable private fun SectionHeader(title: String, trailing: String) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, fontSize = 18.sp, color = Ink); if (trailing.isNotBlank()) Text(trailing.uppercase(), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .8.sp) } }
@Composable private fun EmptyCard(title: String, body: String, icon: androidx.compose.ui.graphics.vector.ImageVector) { Card(shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, Gold.copy(alpha = .22f)), colors = CardDefaults.cardColors(containerColor = CardSurface)) { Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) { Surface(shape=CircleShape,color=PaleGold,modifier=Modifier.size(54.dp)){Box(contentAlignment=Alignment.Center){Icon(icon,null,tint=Jade,modifier=Modifier.size(25.dp))}}; Spacer(Modifier.height(11.dp)); Text(title, fontWeight = FontWeight.SemiBold, fontFamily=FontFamily.Serif, fontSize=17.sp); Text(body, color = Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top=5.dp)) } } }
@Composable private fun CategoryBar(name: String, value: Double, total: Double, color: Color) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(color)); Text(name, Modifier.weight(1f).padding(start=9.dp), fontSize = 13.sp); Text(formatInr(value), fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }; Spacer(Modifier.height(6.dp)); LinearProgressIndicator(progress = { if (total > 0) (value/total).toFloat().coerceIn(0f,1f) else 0f }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = color, trackColor = PaleGold.copy(alpha=.48f)) }
@Composable private fun TrendCard(month: YearMonth, txs: List<TransactionEntity>) {
    val months = (5 downTo 0).map { month.minusMonths(it.toLong()) }
    val vals = months.map { m -> m to txs.filter { monthFor(it.date) == m.toString() } }
    val maxValue = vals.maxOfOrNull { (_, list) -> maxOf(list.filter { it.type == "Income" }.sumOf { it.amount }, list.filter { it.type == "Expense" }.sumOf { it.amount }) } ?: 0.0
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        SectionHeader("Income & expense trend", "Last 6 months")
        if (maxValue <= 0) EmptyCard("No trend data yet", "Monthly comparisons appear when transactions are recorded.", Icons.Default.ShowChart)
        else Card(shape=RoundedCornerShape(20.dp)){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)){LegendDot("Income",Green);LegendDot("Expenses",Red)}
            vals.forEach { (m,list) -> val inc=list.filter{it.type=="Income"}.sumOf{it.amount};val exp=list.filter{it.type=="Expense"}.sumOf{it.amount};Row(verticalAlignment=Alignment.CenterVertically){Text(m.format(DateTimeFormatter.ofPattern("MMM",Locale.ENGLISH)),Modifier.width(36.dp),fontSize=10.sp,color=Muted);Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){LinearProgressIndicator(progress={if(maxValue>0)(inc/maxValue).toFloat() else 0f},modifier=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),color=Green,trackColor=PaleGold.copy(alpha=.42f));LinearProgressIndicator(progress={if(maxValue>0)(exp/maxValue).toFloat() else 0f},modifier=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),color=Red,trackColor=PaleGold.copy(alpha=.42f))} }
            }
        }}
    }
}
@Composable private fun LegendDot(label:String,color:Color){Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(8.dp).clip(CircleShape).background(color));Text(label,Modifier.padding(start=5.dp),fontSize=10.sp,color=Muted)}}
@Composable private fun Avatar(name: String, color: Color) { Box(Modifier.size(34.dp).clip(CircleShape).background(color.copy(alpha=.15f)), contentAlignment = Alignment.Center) { Text(name.take(1).uppercase(), color = color, fontWeight = FontWeight.Bold) } }
@Composable private fun TxRow(tx: TransactionEntity, accounts: List<AccountEntity>, members: List<MemberEntity>, onClick: () -> Unit) {
    val isIncome = tx.type == "Income"
    val isTransfer = tx.type == "Transfer"
    val amountColor = if (isIncome) Green else if (isTransfer) Jade else Red
    Card(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Gold.copy(alpha = .20f)),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(15.dp), color = amountColor.copy(alpha = .10f), modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(if (isIncome) Icons.Default.ArrowDownward else if (isTransfer) Icons.Default.SwapHoriz else Icons.Default.ArrowUpward, null, tint = amountColor) }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tx.description.ifBlank { tx.category }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink)
                Text("${tx.category} · ${dateLabel(tx.date)} · ${accounts.find { it.id == tx.accountId }?.name ?: "Account"}", fontSize = 10.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text((if (isIncome) "+ " else if (isTransfer) "↔ " else "− ") + formatInr(tx.amount), color = amountColor, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, fontSize = 13.sp, maxLines = 1)
        }
    }
}
@Composable private fun ReminderRow(r: ReminderEntity, onRecord:()->Unit) { Card(shape=RoundedCornerShape(16.dp)) { Column(Modifier.fillMaxWidth().padding(14.dp)) { Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.NotificationsActive, null, tint=Jade); Column(Modifier.weight(1f).padding(start=10.dp)) { Text(r.title, fontWeight=FontWeight.SemiBold); Text("Due ${dateLabel(r.dueDate)} · ${r.repeat.lowercase()} reminder", color=Muted, fontSize=11.sp) }; Text(formatInr(r.amount), fontWeight=FontWeight.Bold) }; TextButton(onClick=onRecord,modifier=Modifier.align(Alignment.End)){Text("Review & add transaction")} } } }

@Composable private fun TransactionsScreen(txs: List<TransactionEntity>, accounts: List<AccountEntity>, members: List<MemberEntity>, canManage:Boolean, currentUid:String, categories: List<String>, query: String, onQuery: (String)->Unit, type: String, onType: (String)->Unit, onEdit: (TransactionEntity)->Unit, onDelete: (TransactionEntity)->Unit, hindi:Boolean) {
    var chosenCategory by remember { mutableStateOf("All categories") }; var chosenAccount by remember { mutableStateOf("All accounts") }; var chosenMonth by remember { mutableStateOf("All months") }; var sort by remember { mutableStateOf("Newest first") }
    val monthOptions = listOf("All months") + txs.map { monthFor(it.date) }.filter { it.isNotBlank() }.distinct().sortedDescending()
    val shown = txs.filter { (chosenCategory == "All categories" || it.category == chosenCategory) && (chosenAccount == "All accounts" || accounts.find { a -> a.id == it.accountId }?.name == chosenAccount) && (chosenMonth == "All months" || monthFor(it.date) == chosenMonth) }.let { if (sort == "Oldest first") it.sortedBy { tx -> tx.date } else it.sortedByDescending { tx -> tx.date } }
    Column(Modifier.fillMaxSize().padding(horizontal=18.dp)) {
        Column(Modifier.padding(top = 18.dp, bottom = 12.dp)) {
            Text("HOUSEHOLD LEDGER", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text(if(hindi) "लेनदेन" else "Transactions", fontSize = 27.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = Ink)
        }
        OutlinedTextField(query,onQuery,modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search merchant, category, note…")},leadingIcon={Icon(Icons.Default.Search,null,tint=Jade)},shape=RoundedCornerShape(17.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Gold,unfocusedBorderColor=Gold.copy(alpha=.35f),focusedContainerColor=CardSurface,unfocusedContainerColor=CardSurface))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) { listOf("All","Income","Expense","Transfer").forEach { FilterChip(selected=type==it,onClick={onType(it)},label={Text(it)}) } }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(155.dp)){SelectField("Month",chosenMonth,monthOptions,{chosenMonth=it})}
            Box(Modifier.width(165.dp)){SelectField("Category",chosenCategory,listOf("All categories")+(categories+txs.map{it.category}).distinct(),{chosenCategory=it})}
            Box(Modifier.width(155.dp)){SelectField("Account",chosenAccount,listOf("All accounts")+accounts.map{it.name},{chosenAccount=it})}
            Box(Modifier.width(145.dp)){SelectField("Sort",sort,listOf("Newest first","Oldest first"),{sort=it})}
        }
        if(shown.isEmpty()) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){EmptyCard("Nothing found","Try another filter or add your first transaction.",Icons.Default.ReceiptLong)}
        else LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(top=10.dp,bottom=95.dp)){ items(shown,key={"tx${it.id}"}) { tx -> Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) { Box(Modifier.weight(1f)){TxRow(tx,accounts,members,onClick={if(tx.createdByUid==currentUid)onEdit(tx)})}; if(tx.createdByUid==currentUid)IconButton(onClick={onEdit(tx)},modifier=Modifier.size(40.dp).clip(CircleShape).background(PaleGold)) { Icon(Icons.Default.Edit,"Edit transaction",tint=Jade,modifier=Modifier.size(18.dp)) }; if(canManage || tx.createdByUid==currentUid)IconButton(onClick={onDelete(tx)},modifier=Modifier.size(40.dp).clip(CircleShape).background(Color(0xFFF7E8E2))) { Icon(Icons.Default.DeleteOutline,"Delete transaction",tint=Red,modifier=Modifier.size(18.dp)) } } } }
    }
}
@Composable private fun BudgetsScreen(month:YearMonth,budgets:List<BudgetEntity>,txs:List<TransactionEntity>,members:List<MemberEntity>,canManage:Boolean,onAdd:()->Unit,onDelete:(BudgetEntity)->Unit,hindi:Boolean){
    val active=budgets.filter{it.month==month.toString()}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Budgets",fontSize=27.sp,fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,color=Ink);Text("Plan your household's monthly spending",color=Muted,fontSize=12.sp)};FilledTonalButton(onClick=onAdd){Icon(Icons.Default.Add,null);Text(" Set budget")} } }
        item { MonthPicker(month,{}, {}) }
        if(active.isEmpty()) item { EmptyCard("No budgets for this month","Create a household or category budget to track your limits.",Icons.Default.PieChart) }
        items(active,key={"budget${it.id}"}){ b ->
            val used=txs.filter{monthFor(it.date)==b.month && it.type=="Expense" && (b.category=="All expenses"||it.category==b.category) && (b.memberId==0L||splitMap(it.beneficiarySplits).containsKey(b.memberId))}.sumOf{if(b.memberId==0L)it.amount else splitMap(it.beneficiarySplits)[b.memberId]?:0.0}
            Card(shape=RoundedCornerShape(20.dp)){Column(Modifier.padding(17.dp)){Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(b.category,fontWeight=FontWeight.Bold,fontSize=16.sp);Text(if(b.memberId==0L)"Household budget" else "${members.find{it.id==b.memberId}?.name?:"Member"}'s budget",fontSize=11.sp,color=Muted)};if(canManage)IconButton(onClick={onDelete(b)}){Icon(Icons.Default.DeleteOutline,null,tint=Muted)} };Spacer(Modifier.height(10.dp));LinearProgressIndicator(progress={if(b.amount>0)(used/b.amount).toFloat().coerceIn(0f,1f) else 0f},modifier=Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),color=if(used>b.amount)Red else Jade,trackColor=PaleGold.copy(alpha=.5f));Spacer(Modifier.height(9.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("${formatInr(used)} used",fontSize=12.sp);Text("${formatInr((b.amount-used).coerceAtLeast(0.0))} left of ${formatInr(b.amount)}",fontSize=12.sp,color=if(used>b.amount)Red else Muted)};if(used/b.amount>=.8) Text(if(used>b.amount)"Over budget" else "Approaching your limit",color=if(used>b.amount)Red else Color(0xFFB07820),fontSize=11.sp,modifier=Modifier.padding(top=8.dp))} }
        }
    }
}

@Composable private fun FamilyScreen(members:List<MemberEntity>,txs:List<TransactionEntity>,canManage:Boolean,onAdd:()->Unit,onRemove:(MemberEntity)->Unit,onUpdate:(MemberEntity,String)->Unit,hindi:Boolean){
    var confirm by remember{mutableStateOf<MemberEntity?>(null)}
    var editing by remember{mutableStateOf<MemberEntity?>(null)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){item{Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Family",fontSize=27.sp,fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,color=Ink);Text("Shared through Firebase · invite acceptance required",color=Muted,fontSize=12.sp)};if(canManage)FilledTonalButton(onClick=onAdd){Icon(Icons.Default.PersonAdd,null);Text(" Invite")}}}
        item{Card(shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,Gold.copy(alpha=.25f)),colors=CardDefaults.cardColors(containerColor=PaleGold)){Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.PrivacyTip,null,tint=Jade);Text("Household records sync through Firebase. A family profile becomes active only after its invite is accepted.",Modifier.padding(start=10.dp),fontSize=12.sp,color=Ink)}}}
        if(members.isEmpty())item{EmptyCard("Add a family member","Profiles help you attribute purchases and understand spending.",Icons.Default.Groups)}
        items(members,key={"mem${it.id}"}){m->val spend=txs.filter{it.type=="Expense"}.sumOf{splitMap(it.beneficiarySplits)[m.id]?:if(it.beneficiarySplits.isBlank()&&it.payerMemberId==m.id)it.amount else 0.0};Card(shape=RoundedCornerShape(19.dp)){Row(Modifier.fillMaxWidth().padding(15.dp),verticalAlignment=Alignment.CenterVertically){Avatar(m.name,Color(m.color));Column(Modifier.weight(1f).padding(start=12.dp)){Text(m.name,fontWeight=FontWeight.Bold);Text(if(m.status=="Invited")"Invite pending · ${m.email}" else "${m.relation.ifBlank { "Family" }} · Spent ${formatInr(spend)}",color=Muted,fontSize=11.sp)};if(canManage&&m.status!="Invited")IconButton(onClick={editing=m}){Icon(Icons.Default.Edit,null,tint=Muted)};if(canManage&&m.relation!="Owner")IconButton(onClick={confirm=m}){Icon(Icons.Default.DeleteOutline,null,tint=Muted)}}}}
    }
    confirm?.let{m->AlertDialog(onDismissRequest={confirm=null},title={Text("Remove ${m.name}?")},text={Text("Past transaction split records remain saved, but this profile will be removed.")},confirmButton={TextButton(onClick={onRemove(m);confirm=null}){Text("Remove",color=Red)}},dismissButton={TextButton(onClick={confirm=null}){Text("Cancel")}})}
    editing?.let{m->MemberDialog(initialName=m.name,onDismiss={editing=null},onSave={name->onUpdate(m,name);editing=null},hindi=hindi)}
}

@Composable private fun SettingsScreen(accounts:List<AccountEntity>,categories:List<CategoryEntity>,hindi:Boolean,isOwner:Boolean,households:List<HouseholdSummary>,activeHouseholdId:String,onSwitchHousehold:(String)->Unit,onHindi:(Boolean)->Unit,onAccount:()->Unit,onCategory:()->Unit,onReports:()->Unit,txs:List<TransactionEntity>,members:List<MemberEntity>,onDeleteAccount:(AccountEntity)->Unit,onDeleteData:()->Unit,onSignOut:()->Unit,adsRemoved:Boolean,manualAdFree:Boolean,manualAdFreeExpiresAtMillis:Long?,onPurchase:()->Unit){
    val balances=accountBalances(accounts,txs)
    var deletingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){item{Text("Settings",fontSize=27.sp,fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,color=Ink);Text("Manage your household setup and data",color=Muted,fontSize=12.sp)}
        item {
            Card(Modifier.fillMaxWidth().clickable(onClick = onPurchase), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Gold.copy(alpha = .45f)), colors = CardDefaults.cardColors(containerColor = PaleGold)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Star, null, tint = Jade)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(if (adsRemoved) "Finora Plus is active" else "Remove ads with Finora Plus", fontWeight = FontWeight.Bold, color = Ink)
                        val accessLabel = if (manualAdFree) {
                            manualAdFreeExpiresAtMillis?.let { millis ->
                                "Manual access · Until ${java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))}"
                            } ?: "Manual access · No expiry"
                        } else "Monthly or yearly subscription"
                        Text(accessLabel, color = Muted, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
        }
        if(households.size>1) {
            val label: (HouseholdSummary) -> String = { household -> "${household.name} · ${if(household.role == "owner") "Owner" else "Member"} · ${household.id.takeLast(4)}" }
            val options = households.map(label)
            val selected = households.find { it.id == activeHouseholdId }?.let(label) ?: "Choose household"
            item { SelectField("Active household", selected, options, { choice ->
                households.find { label(it) == choice }?.let { onSwitchHousehold(it.id) }
            }) }
        }
        item{Text("ACCOUNTS",fontSize=11.sp,fontWeight=FontWeight.Bold,color=Muted,modifier=Modifier.padding(top=8.dp))}
        if(accounts.isEmpty())item{EmptyCard("No accounts","Add an account to record transactions.",Icons.Default.AccountBalanceWallet)}
        items(accounts,key={"acc${it.id}"}){a->Card(shape=RoundedCornerShape(17.dp)){Row(Modifier.fillMaxWidth().padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(accountIcon(a.kind),null,tint=Jade);Column(Modifier.weight(1f).padding(start=12.dp)){Text(a.name,fontWeight=FontWeight.SemiBold);Text("${a.kind} · opening ${formatInr(a.openingBalance)}",color=Muted,fontSize=11.sp)};Text(formatInr(balances[a.id]?:0.0),fontWeight=FontWeight.Bold);if(isOwner&&txs.none{it.accountId==a.id||it.toAccountId==a.id})IconButton(onClick={deletingAccount=a}){Icon(Icons.Default.DeleteOutline,null,tint=Muted)}}}}
        item{OutlinedButton(onClick=onAccount,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Text(" Add account")}}
        item{Text("PREFERENCES",fontSize=11.sp,fontWeight=FontWeight.Bold,color=Muted,modifier=Modifier.padding(top=8.dp))}
        item{Card(shape=RoundedCornerShape(17.dp)){Row(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Language,null,tint=Jade);Column(Modifier.weight(1f).padding(start=12.dp)){Text("Language",fontWeight=FontWeight.SemiBold);Text("English / हिन्दी",color=Muted,fontSize=11.sp)};Switch(checked=hindi,onCheckedChange=onHindi)}}}
        item{Card(shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth().clickable{onCategory()}){Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Category,null,tint=Jade);Text("Manage categories",Modifier.weight(1f).padding(start=12.dp),fontWeight=FontWeight.SemiBold);Text("${categories.size}",color=Muted);Icon(Icons.Default.ChevronRight,null,tint=Muted)}}}
        item{Card(shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth().clickable{onReports()}){Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.FileDownload,null,tint=Jade);Column(Modifier.weight(1f).padding(start=12.dp)){Text("Reports & export",fontWeight=FontWeight.SemiBold);Text(if (adsRemoved) "Date range, summaries and CSV export" else "Watch one rewarded ad for each report view",color=Muted,fontSize=11.sp)};Icon(Icons.Default.ChevronRight,null,tint=Muted)}}}
        item{Card(shape=RoundedCornerShape(18.dp)){Column(Modifier.padding(16.dp)){Text("Privacy & local storage",fontWeight=FontWeight.SemiBold);Text("Finance records sync with your Firebase household and are cached locally by Room. No bank connection, SMS access or background transaction import.",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=7.dp))}}}
        item{OutlinedButton(onClick=onSignOut,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Logout,null);Text(" Sign out")}}
        if(isOwner)item{OutlinedButton(onClick=onDeleteData,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Red)){Icon(Icons.Default.DeleteForever,null);Text(" Delete financial activity")}}
        item{Text("FINORA · v1.0",color=Muted,fontSize=10.sp,modifier=Modifier.fillMaxWidth().padding(10.dp),textAlign=androidx.compose.ui.text.style.TextAlign.Center)}
    }
    deletingAccount?.let{a->AlertDialog(onDismissRequest={deletingAccount=null},title={Text("Delete ${a.name}?")},text={Text("This account has no linked transactions and will be removed from this device.")},confirmButton={TextButton(onClick={onDeleteAccount(a);deletingAccount=null}){Text("Delete",color=Red)}},dismissButton={TextButton(onClick={deletingAccount=null}){Text("Cancel")}})}
}
private fun accountIcon(kind:String)=when(kind){"Bank"->Icons.Default.AccountBalance;"Credit Card"->Icons.Default.CreditCard;"UPI"->Icons.Default.PhoneAndroid;"Wallet"->Icons.Default.AccountBalanceWallet;else->Icons.Default.Payments}
private fun deleteMemberConfirm(member:MemberEntity,vm:FinoraViewModel){vm.deleteMember(member)}
private fun hindiLabel(s:String)=when(s){"Dashboard"->"होम";"Transactions"->"लेनदेन";"Budgets"->"बजट";"Family"->"परिवार";else->"सेटिंग"}
