package com.ultrahacker.finora.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "members")
data class MemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Long = 0xFF6B69D6,
    val email: String = "",
    val phone: String = "",
    val relation: String = "",
    val status: String = "Active",
    val authUid: String = "",
    val inviteId: String = ""
)

@Entity(tableName = "accounts")
data class AccountEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val kind: String, val openingBalance: Double = 0.0, val color: Long = 0xFF6B69D6)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val date: String,
    val type: String,
    val category: String,
    val accountId: Long,
    val toAccountId: Long = 0,
    val description: String = "",
    val payerMemberId: Long = 0,
    val beneficiarySplits: String = "",
    val scope: String = "Personal",
    val splitMethod: String = "Equal",
    val note: String = "",
    val tags: String = "",
    val receiptUri: String = "",
    val createdByUid: String = ""
)

@Entity(tableName = "budgets")
data class BudgetEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val category: String, val amount: Double, val month: String, val memberId: Long = 0)

@Entity(tableName = "reminders")
data class ReminderEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val amount: Double, val dueDate: String, val category: String, val accountId: Long = 0, val repeat: String = "Never", val transactionType: String = "Expense", val completed: Boolean = false)

@Entity(tableName = "categories")
data class CategoryEntity(@PrimaryKey val name: String, val type: String)

data class HouseholdSummary(val id: String, val name: String, val role: String)
