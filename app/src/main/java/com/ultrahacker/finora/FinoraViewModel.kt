package com.ultrahacker.finora

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
    val members = dao.members().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val accounts = dao.accounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions = dao.transactions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val budgets = dao.budgets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reminders = dao.reminders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val categories = dao.categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _ready = MutableStateFlow(false)
    val ready = _ready.asStateFlow()
    init { viewModelScope.launch {
        dao.addCategories((incomeCategories.map { CategoryEntity(it, "Income") } + expenseCategories.map { CategoryEntity(it, "Expense") }))
        if (dao.members().first().isEmpty()) dao.addMember(MemberEntity(name = "You", color = 0xFF6B69D6))
        if (dao.accounts().first().isEmpty()) dao.addAccount(AccountEntity(name = "Cash", kind = "Cash", color = 0xFF20A879))
        _ready.value = true
    } }
    fun saveTransaction(item: TransactionEntity) = viewModelScope.launch { if (item.id == 0L) dao.addTransaction(item) else dao.updateTransaction(item) }
    fun deleteTransaction(item: TransactionEntity) = viewModelScope.launch { dao.deleteTransaction(item) }
    fun addMember(name: String, color: Long) = viewModelScope.launch { if (name.isNotBlank()) dao.addMember(MemberEntity(name = name.trim(), color = color)) }
    fun updateMember(member: MemberEntity, name: String) = viewModelScope.launch { if (name.isNotBlank()) dao.updateMember(member.copy(name = name.trim())) }
    fun addAccount(name: String, kind: String, opening: Double) = viewModelScope.launch { if (name.isNotBlank()) dao.addAccount(AccountEntity(name = name.trim(), kind = kind, openingBalance = opening)) }
    fun deleteMember(item: MemberEntity) = viewModelScope.launch { dao.deleteMember(item) }
    fun deleteAccount(item: AccountEntity) = viewModelScope.launch { dao.deleteAccount(item) }
    fun addBudget(category: String, amount: Double, month: String, memberId: Long) = viewModelScope.launch { if (amount > 0) dao.addBudget(BudgetEntity(category = category, amount = amount, month = month, memberId = memberId)) }
    fun deleteBudget(item: BudgetEntity) = viewModelScope.launch { dao.deleteBudget(item) }
    fun addReminder(title: String, amount: Double, due: String, category: String, accountId: Long, repeat: String, transactionType: String) = viewModelScope.launch { dao.addReminder(ReminderEntity(title = title, amount = amount, dueDate = due, category = category, accountId = accountId, repeat = repeat, transactionType = transactionType)) }
    fun finishReminder(item: ReminderEntity) = viewModelScope.launch {
        if (item.repeat == "Monthly" || item.repeat == "Yearly") {
            val date = runCatching { LocalDate.parse(item.dueDate) }.getOrDefault(LocalDate.now())
            val next = if (item.repeat == "Monthly") date.plusMonths(1) else date.plusYears(1)
            dao.updateReminder(item.copy(dueDate = next.toString()))
        } else dao.deleteReminder(item)
    }
    fun deleteReminder(item: ReminderEntity) = viewModelScope.launch { dao.deleteReminder(item) }
    fun addCategory(name: String, type: String) = viewModelScope.launch { if (name.isNotBlank()) runCatching { dao.addCategory(CategoryEntity(name.trim(), type)) } }
    fun deleteAllHouseholdData() = viewModelScope.launch {
        dao.clearTransactions(); dao.clearBudgets(); dao.clearReminders(); dao.clearMembers(); dao.clearAccounts(); dao.clearCategories()
        dao.addCategories((incomeCategories.map { CategoryEntity(it, "Income") } + expenseCategories.map { CategoryEntity(it, "Expense") }))
    }
    fun currentMonth() = YearMonth.now().toString()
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
