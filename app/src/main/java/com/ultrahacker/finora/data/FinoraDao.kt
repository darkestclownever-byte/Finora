package com.ultrahacker.finora.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    @Upsert suspend fun upsertMembers(items: List<MemberEntity>)
    @Upsert suspend fun upsertAccounts(items: List<AccountEntity>)
    @Upsert suspend fun upsertTransactions(items: List<TransactionEntity>)
    @Upsert suspend fun upsertBudgets(items: List<BudgetEntity>)
    @Upsert suspend fun upsertReminders(items: List<ReminderEntity>)
    @Upsert suspend fun upsertCategories(items: List<CategoryEntity>)
    @Query("DELETE FROM members") suspend fun clearMembersTable()
    @Query("DELETE FROM accounts") suspend fun clearAccountsTable()
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM budgets") suspend fun clearBudgets()
    @Query("DELETE FROM reminders") suspend fun clearReminders()
    @Query("DELETE FROM members") suspend fun clearMembers()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM categories") suspend fun clearCategories()

    @Transaction suspend fun replaceMembers(items: List<MemberEntity>) { clearMembersTable(); upsertMembers(items) }
    @Transaction suspend fun replaceAccounts(items: List<AccountEntity>) { clearAccountsTable(); upsertAccounts(items) }
    @Transaction suspend fun replaceTransactions(items: List<TransactionEntity>) { clearTransactions(); upsertTransactions(items) }
    @Transaction suspend fun replaceBudgets(items: List<BudgetEntity>) { clearBudgets(); upsertBudgets(items) }
    @Transaction suspend fun replaceReminders(items: List<ReminderEntity>) { clearReminders(); upsertReminders(items) }
    @Transaction suspend fun replaceCategories(items: List<CategoryEntity>) { clearCategories(); upsertCategories(items) }
    @Transaction suspend fun clearHouseholdTables() {
        clearTransactions(); clearBudgets(); clearReminders(); clearMembersTable(); clearAccountsTable(); clearCategories()
    }
}

@Database(entities = [MemberEntity::class, AccountEntity::class, TransactionEntity::class, BudgetEntity::class, ReminderEntity::class, CategoryEntity::class], version = 3, exportSchema = false)
abstract class FinoraDatabase : RoomDatabase() {
    abstract fun dao(): FinoraDao
    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE members ADD COLUMN email TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE members ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE members ADD COLUMN relation TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE members ADD COLUMN status TEXT NOT NULL DEFAULT 'Active'")
                db.execSQL("ALTER TABLE members ADD COLUMN authUid TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE members ADD COLUMN inviteId TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN createdByUid TEXT NOT NULL DEFAULT ''")
            }
        }
        @Volatile private var INSTANCE: FinoraDatabase? = null
        fun get(context: android.content.Context): FinoraDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, FinoraDatabase::class.java, "finora.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
        }
    }
}
