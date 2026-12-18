package com.ultrahacker.finora

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultrahacker.finora.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Ink = Color(0xFF20233B)
private val Muted = Color(0xFF85899E)
private val Purple = Color(0xFF625CE5)
private val CanvasBg = Color(0xFFF6F7FB)
private val Green = Color(0xFF168A68)
private val Red = Color(0xFFD95D66)

class MainActivity : ComponentActivity() {
    private val vm: FinoraViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm.setPendingInvite(InviteLink.parse(intent?.data))
        setContent { FinoraApp(vm) }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.setPendingInvite(InviteLink.parse(intent.data))
    }
}

@Composable
private fun FinoraApp(vm: FinoraViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val authUser by vm.authUser.collectAsStateWithLifecycle()
    val sessionReady by vm.sessionReady.collectAsStateWithLifecycle()
    val pendingInvite by vm.pendingInvite.collectAsStateWithLifecycle()
    val authMessage by vm.message.collectAsStateWithLifecycle()
    val authBusy by vm.busy.collectAsStateWithLifecycle()
    val isOwner by vm.isOwner.collectAsStateWithLifecycle()
    if (authUser == null || !sessionReady) {
        MaterialTheme(colorScheme = lightColorScheme(primary = Purple, background = CanvasBg, surface = Color.White, onSurface = Ink)) {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                AuthScreen(pendingInvite, authMessage, authBusy, onLogin = vm::signIn, onRegister = vm::register)
                if (pendingInvite != null && authUser != null) {
                    AcceptInviteDialog(member = null, onDismiss = { vm.clearPendingInvite(); vm.signOut() }, onAccept = vm::acceptInvite, busy = authBusy, message = authMessage)
                }
            }
        }
        return
    }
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
    var showMember by remember { mutableStateOf(false) }; var showAccount by remember { mutableStateOf(false) }; var showDeleteData by remember { mutableStateOf(false) }; var showBudget by remember { mutableStateOf(false) }; var showReminder by remember { mutableStateOf(false) }; var showCategory by remember { mutableStateOf(false) }; var showReports by remember { mutableStateOf(false) }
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

    MaterialTheme(colorScheme = lightColorScheme(primary = Purple, background = CanvasBg, surface = Color.White, onBackground = Ink, onSurface = Ink)) {
        Scaffold(containerColor = CanvasBg, bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                listOf("Dashboard" to Icons.Default.Home, "Transactions" to Icons.Default.ReceiptLong, "Budgets" to Icons.Default.PieChart, "Family" to Icons.Default.Groups, "Settings" to Icons.Default.Settings).forEach { (label, icon) ->
                    NavigationBarItem(selected = tab == label, onClick = { tab = label }, icon = { Icon(icon, null) }, label = { Text(if (hindi) hindiLabel(label) else label, fontSize = 10.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Purple, indicatorColor = Color(0xFFEAE9FF), selectedTextColor = Purple))
                }
            }
        }, floatingActionButton = {
            if (tab == "Dashboard" || tab == "Transactions") ExtendedFloatingActionButton(onClick = { editTx = null; showTx = true }, containerColor = Purple, contentColor = Color.White, icon = { Icon(Icons.Default.Add, null) }, text = { Text(if (hindi) "जोड़ें" else "Add transaction") })
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!ready) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Purple) }
                else when (tab) {
                    "Dashboard" -> DashboardScreen(month, { month = month.plusMonths(1) }, { month = month.minusMonths(1) }, members, selectedMember, { selectedMember = it }, monthTx, monthIncome, monthExpense, remaining, budgetTotal, accounts, txs, reminders, onTransaction = { tx -> if(tx.createdByUid==authUser?.uid) { editTx = tx; showTx = true } }, onReminders = { showReminder = true }, onRecordReminder = { reminder -> pendingReminder=reminder; editTx = TransactionEntity(amount=reminder.amount,date=reminder.dueDate,type=reminder.transactionType,category=reminder.category,accountId=reminder.accountId,description=reminder.title,payerMemberId=members.firstOrNull()?.id?:0L); showTx=true }, onReports = { showReports = true }, hindi = hindi)
                    "Transactions" -> TransactionsScreen(filtered, accounts, members, isOwner, authUser?.uid.orEmpty(), categories.map { it.name }.distinct(), query, { query = it }, filterType, { filterType = it }, { editTx = it; showTx = true }, { deleteTx = it }, hindi)
                    "Budgets" -> BudgetsScreen(month, budgets, txs, members, isOwner, onAdd = { showBudget = true }, onDelete = { vm.deleteBudget(it) }, hindi = hindi)
                    "Family" -> FamilyScreen(members, txs, isOwner, { showMember = true }, { member -> deleteMemberConfirm(member, vm) }, { member, name -> vm.updateMember(member, name) }, { member -> vm.resendInvite(member.inviteId) { link -> openInviteEmail(context, member.email, link) } }, hindi)
                    else -> SettingsScreen(accounts, categories, hindi, isOwner, { hindi = it; context.getSharedPreferences("finora_settings", 0).edit().putBoolean("hindi", it).apply() }, { showAccount = true }, { showCategory = true }, { showReports = true }, txs, members, { vm.deleteAccount(it) }, { showDeleteData = true }, { vm.signOut() })
                }
            }
        }
        if (showTx) TransactionDialog(editTx, accounts, members, currentMember, categories, onDismiss = { showTx = false; pendingReminder = null }, onSave = { vm.saveTransaction(it); pendingReminder?.let(vm::finishReminder); pendingReminder = null; showTx = false }, hindi = hindi)
        if (showMember) InviteMemberDialog(onDismiss = { showMember = false }, onSend = { name, email, phone, relation ->
            vm.createInvite(name, email, phone, relation) { link ->
                showMember = false
                openInviteEmail(context, email, link)
            }
        })
        if (showAccount) AccountDialog(onDismiss = { showAccount = false }, onSave = { n,k,b -> vm.addAccount(n,k,b); showAccount = false }, hindi = hindi)
        if (showBudget) BudgetDialog(month, members, categories, onDismiss = { showBudget = false }, onSave = { c,a,m -> vm.addBudget(c,a,monthKey,m); showBudget = false }, hindi = hindi)
        if (showReminder) ReminderDialog(accounts, categories, onDismiss = { showReminder = false }, onSave = { title,amount,date,cat,account,repeat,reminderType -> vm.addReminder(title,amount,date,cat,account,repeat,reminderType); showReminder = false }, hindi = hindi)
        if (showCategory) CategoryDialog(onDismiss = { showCategory = false }, onSave = { n,t -> vm.addCategory(n,t); showCategory = false }, hindi = hindi)
        if (showReports) ReportDialog(txs, members, accounts, onDismiss = { showReports = false }, onExport = { csv -> pendingCsv = csv; csvDocument.launch("finora-transactions.csv") }, hindi = hindi)
        pendingInvite?.let { invite ->
            AcceptInviteDialog(member = members.firstOrNull { it.inviteId == invite.inviteId }, onDismiss = { vm.clearPendingInvite() }, onAccept = vm::acceptInvite, busy = authBusy, message = authMessage)
        }
        deleteTx?.let { item -> AlertDialog(onDismissRequest = { deleteTx = null }, title = { Text("Delete transaction?") }, text = { Text("This transaction will be permanently removed from this device.") }, confirmButton = { TextButton(onClick = { vm.deleteTransaction(item); deleteTx = null }) { Text("Delete", color = Red) } }, dismissButton = { TextButton(onClick = { deleteTx = null }) { Text("Cancel") } }) }
        if (showDeleteData) AlertDialog(onDismissRequest={showDeleteData=false},title={Text("Delete household financial activity?")},text={Text("This permanently removes transactions, budgets and reminders from the household. Accounts, family profiles and categories will remain.")},confirmButton={TextButton(onClick={vm.deleteAllHouseholdData();showDeleteData=false}){Text("Delete activity",color=Red)}},dismissButton={TextButton(onClick={showDeleteData=false}){Text("Cancel")}})
    }
}

@Composable
private fun DashboardScreen(month: YearMonth, next: () -> Unit, prev: () -> Unit, members: List<MemberEntity>, selected: Long, onMember: (Long) -> Unit, txs: List<TransactionEntity>, income: Double, expense: Double, remaining: Double, budget: Double, accounts: List<AccountEntity>, allTx: List<TransactionEntity>, reminders: List<ReminderEntity>, onTransaction: (TransactionEntity) -> Unit, onReminders: () -> Unit, onRecordReminder: (ReminderEntity) -> Unit, onReports: () -> Unit, hindi: Boolean) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Finora", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink); Text(if (hindi) "आपके परिवार का पैसा, एक नज़र में" else "Your family's money, in one place", color = Muted, fontSize = 13.sp) }; IconButton(onClick = onReports) { Icon(Icons.Default.Assessment, "Reports", tint = Purple) } } }
        item { MonthPicker(month, prev, next) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = selected == 0L, onClick = { onMember(0) }, label = { Text(if (hindi) "पूरा परिवार" else "Everyone") }); members.forEach { FilterChip(selected = selected == it.id, onClick = { onMember(it.id) }, label = { Text(it.name) }) } } }
        if (allTx.isEmpty()) item { EmptyCard(if(hindi)"अपनी शुरुआत करें" else "Your household starts here",if(hindi)"पहली आय या खर्च जोड़ें। कोई डेमो वित्तीय डेटा नहीं है।" else "Add your first income or expense. Finora contains no demo financial data.",Icons.Default.Add) }
        else {
            item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(if(hindi)"आय" else "Income", formatInr(income), Icons.Default.ArrowDownward, Green, Modifier.weight(1f))
                MetricCard(if(hindi)"खर्च" else "Expenses", formatInr(expense), Icons.Default.ArrowUpward, Red, Modifier.weight(1f))
            } }
            item { Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Ink)) { Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(if(hindi)"मासिक बचत" else "MONTHLY SAVINGS", color = Color(0xFFB7B9CC), fontSize = 11.sp, fontWeight = FontWeight.SemiBold); Text(formatInr(income-expense), color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold) }; Text(if (income > 0) "${((income-expense)/income*100).toInt()}%" else "—", color = Color(0xFFA9F1D1), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(15.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Budget remaining", color = Color(0xFFB7B9CC), fontSize = 12.sp); Text(if (budget > 0) formatInr(remaining) else "No budget set", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) }
                if (budget > 0) { Spacer(Modifier.height(9.dp)); LinearProgressIndicator(progress = { (expense / budget).coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = if (expense > budget) Color(0xFFFF858A) else Color(0xFF9DE8C9), trackColor = Color(0xFF42455A)) }
            } } }
        }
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
        if (due.isEmpty()) item { Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { onReminders() }) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.NotificationsNone, null, tint = Purple); Text("No upcoming reminders", Modifier.weight(1f).padding(start=10.dp), color = Muted); TextButton(onClick = onReminders) { Text("Add") } } } }
        else items(due, key = { "rem${it.id}" }) { ReminderRow(it, onRecord = { onRecordReminder(it) }) }
    }
}

private val chartColors = listOf(Color(0xFF625CE5), Color(0xFFFFA45B), Color(0xFF3CB89A), Color(0xFFEB6B88), Color(0xFF5D9AE5))
@Composable private fun MonthPicker(month: YearMonth, prev: () -> Unit, next: () -> Unit) {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) { Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = prev) { Icon(Icons.Default.ChevronLeft, null) }; Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), fontWeight = FontWeight.Bold); Text("Financial year ${if (month.monthValue >= 4) month.year else month.year-1}–${(if (month.monthValue >= 4) month.year else month.year-1)+1}", color = Muted, fontSize = 10.sp) }; IconButton(onClick = next) { Icon(Icons.Default.ChevronRight, null) } } }
}
@Composable private fun MetricCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(15.dp)) { Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp)); Spacer(Modifier.height(12.dp)); Text(title, color = Muted, fontSize = 12.sp); Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
}
@Composable private fun SectionHeader(title: String, trailing: String) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp); if (trailing.isNotBlank()) Text(trailing, color = Muted, fontSize = 11.sp) } }
@Composable private fun EmptyCard(title: String, body: String, icon: androidx.compose.ui.graphics.vector.ImageVector) { Card(shape = RoundedCornerShape(20.dp)) { Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(icon, null, tint = Color(0xFFB8B9CE), modifier = Modifier.size(30.dp)); Spacer(Modifier.height(9.dp)); Text(title, fontWeight = FontWeight.SemiBold); Text(body, color = Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top=5.dp)) } } }
@Composable private fun CategoryBar(name: String, value: Double, total: Double, color: Color) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(color)); Text(name, Modifier.weight(1f).padding(start=9.dp), fontSize = 13.sp); Text(formatInr(value), fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }; Spacer(Modifier.height(6.dp)); LinearProgressIndicator(progress = { if (total > 0) (value/total).toFloat().coerceIn(0f,1f) else 0f }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = color, trackColor = Color(0xFFF0F0F5)) }
@Composable private fun TrendCard(month: YearMonth, txs: List<TransactionEntity>) {
    val months = (5 downTo 0).map { month.minusMonths(it.toLong()) }
    val vals = months.map { m -> m to txs.filter { monthFor(it.date) == m.toString() } }
    val maxValue = vals.maxOfOrNull { (_, list) -> maxOf(list.filter { it.type == "Income" }.sumOf { it.amount }, list.filter { it.type == "Expense" }.sumOf { it.amount }) } ?: 0.0
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        SectionHeader("Income & expense trend", "Last 6 months")
        if (maxValue <= 0) EmptyCard("No trend data yet", "Monthly comparisons appear when transactions are recorded.", Icons.Default.ShowChart)
        else Card(shape=RoundedCornerShape(20.dp)){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)){LegendDot("Income",Green);LegendDot("Expenses",Red)}
            vals.forEach { (m,list) -> val inc=list.filter{it.type=="Income"}.sumOf{it.amount};val exp=list.filter{it.type=="Expense"}.sumOf{it.amount};Row(verticalAlignment=Alignment.CenterVertically){Text(m.format(DateTimeFormatter.ofPattern("MMM",Locale.ENGLISH)),Modifier.width(36.dp),fontSize=10.sp,color=Muted);Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){LinearProgressIndicator(progress={if(maxValue>0)(inc/maxValue).toFloat() else 0f},modifier=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),color=Green,trackColor=Color(0xFFF2F2F6));LinearProgressIndicator(progress={if(maxValue>0)(exp/maxValue).toFloat() else 0f},modifier=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),color=Red,trackColor=Color(0xFFF2F2F6))} }
            }
        }}
    }
}
@Composable private fun LegendDot(label:String,color:Color){Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(8.dp).clip(CircleShape).background(color));Text(label,Modifier.padding(start=5.dp),fontSize=10.sp,color=Muted)}}
@Composable private fun Avatar(name: String, color: Color) { Box(Modifier.size(34.dp).clip(CircleShape).background(color.copy(alpha=.15f)), contentAlignment = Alignment.Center) { Text(name.take(1).uppercase(), color = color, fontWeight = FontWeight.Bold) } }
@Composable private fun TxRow(tx: TransactionEntity, accounts: List<AccountEntity>, members: List<MemberEntity>, onClick: () -> Unit) {
    val isIncome = tx.type == "Income"; val isTransfer = tx.type == "Transfer"; val amountColor = if (isIncome) Green else if (isTransfer) Muted else Red
    Card(shape = RoundedCornerShape(17.dp), modifier = Modifier.fillMaxWidth().clickable { onClick() }) { Row(Modifier.padding(horizontal=14.dp, vertical=12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(41.dp).clip(RoundedCornerShape(14.dp)).background(amountColor.copy(alpha=.11f)), contentAlignment=Alignment.Center) { Icon(if (isIncome) Icons.Default.ArrowDownward else if (isTransfer) Icons.Default.SwapHoriz else Icons.Default.ArrowUpward, null, tint=amountColor) }
        Column(Modifier.weight(1f).padding(start=11.dp)) { Text(tx.description.ifBlank { tx.category }, fontWeight=FontWeight.SemiBold, maxLines=1, overflow=TextOverflow.Ellipsis); Text("${tx.category} · ${dateLabel(tx.date)} · ${accounts.find { it.id == tx.accountId }?.name ?: "Account"}", fontSize=10.sp, color=Muted) }
        Text((if (isIncome) "+ " else if (isTransfer) "↔ " else "− ")+formatInr(tx.amount), color=amountColor, fontWeight=FontWeight.Bold, fontSize=13.sp)
    } }
}
@Composable private fun ReminderRow(r: ReminderEntity, onRecord:()->Unit) { Card(shape=RoundedCornerShape(16.dp)) { Column(Modifier.fillMaxWidth().padding(14.dp)) { Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.NotificationsActive, null, tint=Purple); Column(Modifier.weight(1f).padding(start=10.dp)) { Text(r.title, fontWeight=FontWeight.SemiBold); Text("Due ${dateLabel(r.dueDate)} · ${r.repeat.lowercase()} reminder", color=Muted, fontSize=11.sp) }; Text(formatInr(r.amount), fontWeight=FontWeight.Bold) }; TextButton(onClick=onRecord,modifier=Modifier.align(Alignment.End)){Text("Review & add transaction")} } } }

@Composable private fun TransactionsScreen(txs: List<TransactionEntity>, accounts: List<AccountEntity>, members: List<MemberEntity>, canManage:Boolean, currentUid:String, categories: List<String>, query: String, onQuery: (String)->Unit, type: String, onType: (String)->Unit, onEdit: (TransactionEntity)->Unit, onDelete: (TransactionEntity)->Unit, hindi:Boolean) {
    var chosenCategory by remember { mutableStateOf("All categories") }; var chosenAccount by remember { mutableStateOf("All accounts") }; var chosenMonth by remember { mutableStateOf("All months") }; var sort by remember { mutableStateOf("Newest first") }
    val monthOptions = listOf("All months") + txs.map { monthFor(it.date) }.filter { it.isNotBlank() }.distinct().sortedDescending()
    val shown = txs.filter { (chosenCategory == "All categories" || it.category == chosenCategory) && (chosenAccount == "All accounts" || accounts.find { a -> a.id == it.accountId }?.name == chosenAccount) && (chosenMonth == "All months" || monthFor(it.date) == chosenMonth) }.let { if (sort == "Oldest first") it.sortedBy { tx -> tx.date } else it.sortedByDescending { tx -> tx.date } }
    Column(Modifier.fillMaxSize().padding(horizontal=18.dp)) {
        Text(if(hindi) "लेनदेन" else "Transactions", fontSize=25.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=18.dp,bottom=12.dp))
        OutlinedTextField(query,onQuery,modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search merchant, category, note…")},leadingIcon={Icon(Icons.Default.Search,null)},shape=RoundedCornerShape(16.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) { listOf("All","Income","Expense","Transfer").forEach { FilterChip(selected=type==it,onClick={onType(it)},label={Text(it)}) } }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(155.dp)){SelectField("Month",chosenMonth,monthOptions,{chosenMonth=it})}
            Box(Modifier.width(165.dp)){SelectField("Category",chosenCategory,listOf("All categories")+(categories+txs.map{it.category}).distinct(),{chosenCategory=it})}
            Box(Modifier.width(155.dp)){SelectField("Account",chosenAccount,listOf("All accounts")+accounts.map{it.name},{chosenAccount=it})}
            Box(Modifier.width(145.dp)){SelectField("Sort",sort,listOf("Newest first","Oldest first"),{sort=it})}
        }
        if(shown.isEmpty()) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){EmptyCard("Nothing found","Try another filter or add your first transaction.",Icons.Default.ReceiptLong)}
        else LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(top=10.dp,bottom=95.dp)){ items(shown,key={"tx${it.id}"}) { tx -> Row(verticalAlignment=Alignment.CenterVertically) { Box(Modifier.weight(1f)){TxRow(tx,accounts,members,onClick={if(tx.createdByUid==currentUid)onEdit(tx)})}; if(tx.createdByUid==currentUid)IconButton(onClick={onEdit.bind(tx)}) { Icon(Icons.Default.Edit,null,tint=Muted) }; if(canManage)IconButton(onClick={onDelete.bind(tx)}) { Icon(Icons.Default.DeleteOutline,null,tint=Red) } } } }
    }
}
private fun <T> ((T)->Unit).bind(value:T): ()->Unit = { this(value) }

@Composable private fun BudgetsScreen(month:YearMonth,budgets:List<BudgetEntity>,txs:List<TransactionEntity>,members:List<MemberEntity>,canManage:Boolean,onAdd:()->Unit,onDelete:(BudgetEntity)->Unit,hindi:Boolean){
    val active=budgets.filter{it.month==month.toString()}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Budgets",fontSize=25.sp,fontWeight=FontWeight.Bold);Text("Plan your household's monthly spending",color=Muted,fontSize=12.sp)};FilledTonalButton(onClick=onAdd){Icon(Icons.Default.Add,null);Text(" Set budget")} } }
        item { MonthPicker(month,{}, {}) }
        if(active.isEmpty()) item { EmptyCard("No budgets for this month","Create a household or category budget to track your limits.",Icons.Default.PieChart) }
        items(active,key={"budget${it.id}"}){ b ->
            val used=txs.filter{monthFor(it.date)==b.month && it.type=="Expense" && (b.category=="All expenses"||it.category==b.category) && (b.memberId==0L||splitMap(it.beneficiarySplits).containsKey(b.memberId))}.sumOf{if(b.memberId==0L)it.amount else splitMap(it.beneficiarySplits)[b.memberId]?:0.0}
            Card(shape=RoundedCornerShape(20.dp)){Column(Modifier.padding(17.dp)){Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(b.category,fontWeight=FontWeight.Bold,fontSize=16.sp);Text(if(b.memberId==0L)"Household budget" else "${members.find{it.id==b.memberId}?.name?:"Member"}'s budget",fontSize=11.sp,color=Muted)};if(canManage)IconButton(onClick={onDelete(b)}){Icon(Icons.Default.DeleteOutline,null,tint=Muted)} };Spacer(Modifier.height(10.dp));LinearProgressIndicator(progress={if(b.amount>0)(used/b.amount).toFloat().coerceIn(0f,1f) else 0f},modifier=Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),color=if(used>b.amount)Red else Purple,trackColor=Color(0xFFEEEEF4));Spacer(Modifier.height(9.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("${formatInr(used)} used",fontSize=12.sp);Text("${formatInr((b.amount-used).coerceAtLeast(0.0))} left of ${formatInr(b.amount)}",fontSize=12.sp,color=if(used>b.amount)Red else Muted)};if(used/b.amount>=.8) Text(if(used>b.amount)"Over budget" else "Approaching your limit",color=if(used>b.amount)Red else Color(0xFFB07820),fontSize=11.sp,modifier=Modifier.padding(top=8.dp))} }
        }
    }
}

@Composable private fun FamilyScreen(members:List<MemberEntity>,txs:List<TransactionEntity>,canManage:Boolean,onAdd:()->Unit,onRemove:(MemberEntity)->Unit,onUpdate:(MemberEntity,String)->Unit,onResend:(MemberEntity)->Unit,hindi:Boolean){
    var confirm by remember{mutableStateOf<MemberEntity?>(null)}
    var editing by remember{mutableStateOf<MemberEntity?>(null)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){item{Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Family",fontSize=25.sp,fontWeight=FontWeight.Bold);Text("Shared through Firebase · invite acceptance required",color=Muted,fontSize=12.sp)};if(canManage)FilledTonalButton(onClick=onAdd){Icon(Icons.Default.PersonAdd,null);Text(" Invite")}}}
        item{Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFECEBFF))){Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.PrivacyTip,null,tint=Purple);Text("Household records sync through Firebase. A family profile becomes active only after its invite is accepted.",Modifier.padding(start=10.dp),fontSize=12.sp,color=Ink)}}}
        if(members.isEmpty())item{EmptyCard("Add a family member","Profiles help you attribute purchases and understand spending.",Icons.Default.Groups)}
        items(members,key={"mem${it.id}"}){m->val spend=txs.filter{it.type=="Expense"}.sumOf{splitMap(it.beneficiarySplits)[m.id]?:if(it.beneficiarySplits.isBlank()&&it.payerMemberId==m.id)it.amount else 0.0};Card(shape=RoundedCornerShape(19.dp)){Row(Modifier.fillMaxWidth().padding(15.dp),verticalAlignment=Alignment.CenterVertically){Avatar(m.name,Color(m.color));Column(Modifier.weight(1f).padding(start=12.dp)){Text(m.name,fontWeight=FontWeight.Bold);Text(if(m.status=="Invited")"Invite pending · ${m.email}" else "${m.relation.ifBlank { "Family" }} · Spent ${formatInr(spend)}",color=Muted,fontSize=11.sp);if(canManage&&m.status=="Invited")TextButton(onClick={onResend(m)},contentPadding=PaddingValues(0.dp)){Text("Send invite email")}};if(canManage&&m.status!="Invited")IconButton(onClick={editing=m}){Icon(Icons.Default.Edit,null,tint=Muted)};if(canManage&&m.relation!="Owner")IconButton(onClick={confirm=m}){Icon(Icons.Default.DeleteOutline,null,tint=Muted)}}}}
    }
    confirm?.let{m->AlertDialog(onDismissRequest={confirm=null},title={Text("Remove ${m.name}?")},text={Text("Past transaction split records remain saved, but this profile will be removed.")},confirmButton={TextButton(onClick={onRemove(m);confirm=null}){Text("Remove",color=Red)}},dismissButton={TextButton(onClick={confirm=null}){Text("Cancel")}})}
    editing?.let{m->MemberDialog(initialName=m.name,onDismiss={editing=null},onSave={name->onUpdate(m,name);editing=null},hindi=hindi)}
}

@Composable private fun SettingsScreen(accounts:List<AccountEntity>,categories:List<CategoryEntity>,hindi:Boolean,isOwner:Boolean,onHindi:(Boolean)->Unit,onAccount:()->Unit,onCategory:()->Unit,onReports:()->Unit,txs:List<TransactionEntity>,members:List<MemberEntity>,onDeleteAccount:(AccountEntity)->Unit,onDeleteData:()->Unit,onSignOut:()->Unit){
    val balances=accountBalances(accounts,txs)
    var deletingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){item{Text("Settings",fontSize=25.sp,fontWeight=FontWeight.Bold);Text("Manage your household setup and data",color=Muted,fontSize=12.sp)}
        item{Text("ACCOUNTS",fontSize=11.sp,fontWeight=FontWeight.Bold,color=Muted,modifier=Modifier.padding(top=8.dp))}
        if(accounts.isEmpty())item{EmptyCard("No accounts","Add an account to record transactions.",Icons.Default.AccountBalanceWallet)}
        items(accounts,key={"acc${it.id}"}){a->Card(shape=RoundedCornerShape(17.dp)){Row(Modifier.fillMaxWidth().padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(accountIcon(a.kind),null,tint=Purple);Column(Modifier.weight(1f).padding(start=12.dp)){Text(a.name,fontWeight=FontWeight.SemiBold);Text("${a.kind} · opening ${formatInr(a.openingBalance)}",color=Muted,fontSize=11.sp)};Text(formatInr(balances[a.id]?:0.0),fontWeight=FontWeight.Bold);if(isOwner&&txs.none{it.accountId==a.id||it.toAccountId==a.id})IconButton(onClick={deletingAccount=a}){Icon(Icons.Default.DeleteOutline,null,tint=Muted)}}}}
        item{OutlinedButton(onClick=onAccount,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Text(" Add account")}}
        item{Text("PREFERENCES",fontSize=11.sp,fontWeight=FontWeight.Bold,color=Muted,modifier=Modifier.padding(top=8.dp))}
        item{Card(shape=RoundedCornerShape(17.dp)){Row(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Language,null,tint=Purple);Column(Modifier.weight(1f).padding(start=12.dp)){Text("Language",fontWeight=FontWeight.SemiBold);Text("English / हिन्दी",color=Muted,fontSize=11.sp)};Switch(checked=hindi,onCheckedChange=onHindi)}}}
        item{Card(shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth().clickable{onCategory()}){Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Category,null,tint=Purple);Text("Manage categories",Modifier.weight(1f).padding(start=12.dp),fontWeight=FontWeight.SemiBold);Text("${categories.size}",color=Muted);Icon(Icons.Default.ChevronRight,null,tint=Muted)}}}
        item{Card(shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth().clickable{onReports()}){Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.FileDownload,null,tint=Purple);Column(Modifier.weight(1f).padding(start=12.dp)){Text("Reports & export",fontWeight=FontWeight.SemiBold);Text("Date range, summaries and CSV export",color=Muted,fontSize=11.sp)};Icon(Icons.Default.ChevronRight,null,tint=Muted)}}}
        item{Card(shape=RoundedCornerShape(18.dp)){Column(Modifier.padding(16.dp)){Text("Privacy & local storage",fontWeight=FontWeight.SemiBold);Text("Finance records sync with your Firebase household and are cached locally by Room. No bank connection, SMS access or background transaction import.",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=7.dp))}}}
        item{OutlinedButton(onClick=onSignOut,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Logout,null);Text(" Sign out")}}
        if(isOwner)item{OutlinedButton(onClick=onDeleteData,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Red)){Icon(Icons.Default.DeleteForever,null);Text(" Delete financial activity")}}
        item{Text("FINORA · v1.0",color=Muted,fontSize=10.sp,modifier=Modifier.fillMaxWidth().padding(10.dp),textAlign=androidx.compose.ui.text.style.TextAlign.Center)}
    }
    deletingAccount?.let{a->AlertDialog(onDismissRequest={deletingAccount=null},title={Text("Delete ${a.name}?")},text={Text("This account has no linked transactions and will be removed from this device.")},confirmButton={TextButton(onClick={onDeleteAccount(a);deletingAccount=null}){Text("Delete",color=Red)}},dismissButton={TextButton(onClick={deletingAccount=null}){Text("Cancel")}})}
}
private fun accountIcon(kind:String)=when(kind){"Bank"->Icons.Default.AccountBalance;"Credit Card"->Icons.Default.CreditCard;"UPI"->Icons.Default.PhoneAndroid;"Wallet"->Icons.Default.AccountBalanceWallet;else->Icons.Default.Payments}
private fun openInviteEmail(context: android.content.Context, email: String, link: String) {
    val subject = "Finora family invitation"
    val body = "You have been invited to join a Finora household. Install/open Finora, sign in with $email, verify your email, and accept this invite:\n\n$link"
    val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    try {
        context.startActivity(mail)
    } catch (_: android.content.ActivityNotFoundException) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        try {
            context.startActivity(Intent.createChooser(share, "Send Finora invite"))
        } catch (_: android.content.ActivityNotFoundException) {
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Finora invite", body))
            Toast.makeText(context, "Invite link copied. Share it with $email.", Toast.LENGTH_LONG).show()
        }
    }
}
private fun deleteMemberConfirm(member:MemberEntity,vm:FinoraViewModel){vm.deleteMember(member)}
private fun hindiLabel(s:String)=when(s){"Dashboard"->"होम";"Transactions"->"लेनदेन";"Budgets"->"बजट";"Family"->"परिवार";else->"सेटिंग"}
