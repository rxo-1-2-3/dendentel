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
        Appointment::class,
    ],
    version = 4,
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
    abstract fun appointments(): AppointmentDao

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

        /** v3 → v4：アポイントのお客さんの表を追加（既存データは保持）。 */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `appointments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`callEventId` INTEGER, `contactId` INTEGER, `name` TEXT NOT NULL, `number` TEXT NOT NULL, " +
                        "`company` TEXT NOT NULL, `person` TEXT NOT NULL, `email` TEXT NOT NULL, `address` TEXT NOT NULL, " +
                        "`scheduledAt` TEXT NOT NULL, `place` TEXT NOT NULL, `detail` TEXT NOT NULL, `groupName` TEXT, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_appointments_callEventId` ON `appointments` (`callEventId`)")
            }
        }

        fun create(context: Context, inMemory: Boolean = false): AppDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            } else {
                Room.databaseBuilder(context, AppDatabase::class.java, "dendentel.db")
            }
            return builder.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
        }
    }
}
