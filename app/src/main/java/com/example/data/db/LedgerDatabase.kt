package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TagEntity::class,
        TransactionEntity::class,
        TransactionTagEntity::class,
        AttachmentEntity::class,
        BudgetEntity::class,
        RecurringBillEntity::class,
        CandidateBillEntity::class,
        MerchantRuleEntity::class,
        SyncOpEntity::class,
        AppMetaEntity::class,
        QuickTemplateEntity::class,
        SavingsGoalEntity::class,
    ],
    version = DefaultSeedData.SCHEMA_VERSION,
    exportSchema = true,
)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun tagDao(): TagDao
    abstract fun transactionDao(): TransactionDao
    abstract fun transactionTagDao(): TransactionTagDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringBillDao(): RecurringBillDao
    abstract fun candidateBillDao(): CandidateBillDao
    abstract fun merchantRuleDao(): MerchantRuleDao
    abstract fun appMetaDao(): AppMetaDao
    abstract fun quickTemplateDao(): QuickTemplateDao
    abstract fun savingsGoalDao(): SavingsGoalDao

    companion object {
        private const val DB_NAME = "qinghe_ledger.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `quick_templates` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `account_id` TEXT NOT NULL,
                        `to_account_id` TEXT,
                        `category_id` TEXT,
                        `merchant` TEXT,
                        `note` TEXT,
                        `use_count` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_quick_templates_deleted_at_sort_order` ON `quick_templates` (`deleted_at`, `sort_order`)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `billing_day` INTEGER")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `repayment_day` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `refunded_tx_id` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `savings_goals` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `target_amount` INTEGER NOT NULL,
                        `saved_amount` INTEGER NOT NULL,
                        `account_id` TEXT,
                        `deadline_utc` TEXT,
                        `color` TEXT NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `created_at` TEXT NOT NULL,
                        `updated_at` TEXT NOT NULL,
                        `deleted_at` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_savings_goals_deleted_at_completed` ON `savings_goals` (`deleted_at`, `completed`)",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `payment_channel` TEXT")
                db.execSQL("ALTER TABLE `candidate_bills` ADD COLUMN `payment_channel` TEXT")
            }
        }

        fun create(context: Context): LedgerDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LedgerDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }

        fun createInMemory(context: Context): LedgerDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                LedgerDatabase::class.java,
            )
                .allowMainThreadQueries()
                .build()
        }
    }
}
