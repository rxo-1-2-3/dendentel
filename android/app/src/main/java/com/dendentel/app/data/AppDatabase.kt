package com.dendentel.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        GroupEntity::class,
        GroupMember::class,
        ContactMeta::class,
        TemplateEntity::class,
        CallEvent::class,
        MessageEvent::class,
        AuditEvent::class,
        ImportRecord::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun groups(): GroupDao
    abstract fun contactMeta(): ContactMetaDao
    abstract fun templates(): TemplateDao
    abstract fun calls(): CallEventDao
    abstract fun messages(): MessageEventDao
    abstract fun audit(): AuditDao
    abstract fun imports(): ImportDao

    companion object {
        /** v1 → v2：一括登録の取り消し用テーブルを追加（既存データは保持）。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `import_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`batchId` TEXT NOT NULL, `rawContactId` INTEGER NOT NULL, `displayName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
            }
        }

        /** v2 → v3：自動グループの一括登録 ID と、通話記録のグループを追加（既存データは保持）。 */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `groups` ADD COLUMN `importBatchId` TEXT")
                db.execSQL("ALTER TABLE `call_events` ADD COLUMN `groupId` INTEGER")
                db.execSQL("ALTER TABLE `call_events` ADD COLUMN `groupName` TEXT")
            }
        }

        fun create(context: Context, inMemory: Boolean = false): AppDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            } else {
                Room.databaseBuilder(context, AppDatabase::class.java, "dendentel.db")
            }
            return builder.addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
        }
    }
}
