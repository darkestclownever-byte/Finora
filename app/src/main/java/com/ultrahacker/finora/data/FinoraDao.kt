package com.ultrahacker.finora.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface FinoraDao {
    @Query("SELECT * FROM members ORDER BY id") fun members(): Flow<List<MemberEntity>>
    @Query("SELECT * FROM accounts ORDER BY id") fun accounts(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC") fun transactions(): Flow<List<TransactionEntity>>
    @Query("SELECT * FROM budgets ORDER BY month DESC") fun budgets(): Flow<List<BudgetEntity>>
    @Query("SELECT * FROM reminders ORDER BY dueDate") fun reminders(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM categories ORDER BY name") fun categories(): Flow<List<CategoryEntity>>
    @Insert suspend fun addMember(item: MemberEntity): Long
    @Update suspend fun updateMember(item: MemberEntity)
    @Delete suspend fun deleteMember(item: MemberEntity)
    @Insert suspend fun addAccount(item: AccountEntity): Long
    @Update suspend fun updateAccount(item: AccountEntity)
    @Delete suspend fun deleteAccount(item: AccountEntity)
    @Insert suspend fun addTransaction(item: TransactionEntity): Long
    @Update suspend fun updateTransaction(item: TransactionEntity)
    @Delete suspend fun deleteTransaction(item: TransactionEntity)
    @Insert suspend fun addBudget(item: BudgetEntity): Long
    @Delete suspend fun deleteBudget(item: BudgetEntity)
    @Insert suspend fun addReminder(item: ReminderEntity): Long
    @Update suspend fun updateReminder(item: ReminderEntity)
    @Delete suspend fun deleteReminder(item: ReminderEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addCategories(items: List<CategoryEntity>)
    @Insert suspend fun addCategory(item: CategoryEntity)
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM budgets") suspend fun clearBudgets()
    @Query("DELETE FROM reminders") suspend fun clearReminders()
    @Query("DELETE FROM members") suspend fun clearMembers()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM categories") suspend fun clearCategories()
}

@Database(entities = [MemberEntity::class, AccountEntity::class, TransactionEntity::class, BudgetEntity::class, ReminderEntity::class, CategoryEntity::class], version = 1, exportSchema = false)
abstract class FinoraDatabase : RoomDatabase() {
    abstract fun dao(): FinoraDao
    companion object {
        @Volatile private var INSTANCE: FinoraDatabase? = null
        fun get(context: android.content.Context): FinoraDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, FinoraDatabase::class.java, "finora.db").build().also { INSTANCE = it }
        }
    }
}
