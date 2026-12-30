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
        AppContact::class,
        MailTemplate::class,
        ImportLayout::class,
        CustomerProfile::class,
        ScheduledMessage::class,
        CustomerIdEntry::class,
        ReportEntry::class,
        ReportTag::class,
        CallbackReservation::class,
        ErrorEvent::class,
        ImportBatch::class,
        InstallRecord::class,
        ForwardRule::class,
        ForwardLogEntry::class,
    ],
    version = 19,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun groups(): GroupDao
    abstract fun contactMeta(): ContactMetaDao
    abstract fun templates(): TemplateDao
    abstract fun calls(): CallEventDao
    abstract fun messages(): MessageEventDao
    abstract fun audit(): AuditDao

    /** エラーの記録（D-065）。 */
    abstract fun errors(): ErrorDao
    abstract fun imports(): ImportDao
    abstract fun appointments(): AppointmentDao
    abstract fun appContacts(): AppContactDao
    abstract fun mailTemplates(): MailTemplateDao
    abstract fun importLayouts(): ImportLayoutDao
    abstract fun customerProfiles(): CustomerProfileDao
    abstract fun scheduledMessages(): ScheduledMessageDao
    abstract fun customerIds(): CustomerIdDao
    abstract fun reports(): ReportDao
    abstract fun callbacks(): CallbackDao

    /** 取り込み 1 回分の記録（D-072）。 */
    abstract fun importBatches(): ImportBatchDao

    /** 見たことのあるインストールの一覧（D-072）。 */
    abstract fun installs(): InstallDao

    /** SMS の転送ルール（D-074）。 */
    abstract fun forwardRules(): ForwardRuleDao

    /** 転送の記録（D-074）。 */
    abstract fun forwardLog(): ForwardLogDao

    companion object {
        /** データベースの file の名前。 */
        const val NAME = "dendentel.db"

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

        /** v4 → v5：アプリの中だけに保存する連絡先の表を追加（既存データは保持）。 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `app_contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`batchId` TEXT NOT NULL, `name` TEXT NOT NULL, `furigana` TEXT NOT NULL, `company` TEXT NOT NULL, " +
                        "`department` TEXT NOT NULL, `phones` TEXT NOT NULL, `emails` TEXT NOT NULL, `address` TEXT NOT NULL, " +
                        "`memo` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_contacts_batchId` ON `app_contacts` (`batchId`)")
            }
        }

        /** v5 → v6：メールのテンプレートの表を追加（既存データは保持）。 */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mail_templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `subject` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)"
                )
            }
        }

        /** v6 → v7：スプレッドシート連携（ステータス・追加の項目・元の行・列構成）を追加（既存データは保持・D-024）。 */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `app_contacts` ADD COLUMN `sheetStatus` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `app_contacts` ADD COLUMN `extras` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `app_contacts` ADD COLUMN `rawRow` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `app_contacts` ADD COLUMN `layoutId` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `import_layouts` (`id` TEXT NOT NULL, `fileName` TEXT NOT NULL, `headers` TEXT NOT NULL, " +
                        "`mapping` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        /** v7 → v8：アポイント一覧のお客さんの詳細（担当・他社利用・信用取引・保有銘柄・余力・LINE）を追加（2026-12-03）。 */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `customer_profiles` (`key` TEXT NOT NULL, `contactId` INTEGER, `number` TEXT NOT NULL, " +
                        "`salesRep` TEXT NOT NULL, `otherCompany` TEXT NOT NULL, `marginTrading` TEXT NOT NULL, `holdings` TEXT NOT NULL, " +
                        "`budget` TEXT NOT NULL, `line` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))"
                )
            }
        }

        /** v8 → v9：SMS の送信予約の表を追加（2026-12-03・D-027。既存データは保持）。 */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `scheduled_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `contactId` INTEGER, " +
                        "`name` TEXT NOT NULL, `number` TEXT NOT NULL, `body` TEXT NOT NULL, `scheduledAt` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, `resultText` TEXT NOT NULL, `bootCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `doneAt` INTEGER)"
                )
            }
        }

        /** v9 → v10：顧客ID（電話番号ごと）の表を追加（2026-12-05・D-030。既存データは保持）。 */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `customer_ids` (`numberKey` TEXT NOT NULL, `customerNo` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`numberKey`))"
                )
            }
        }

        /**
         * v13：再コール予約（D-061）。`callbacks` を足す。既存のデータはそのまま触らない。
         * 表を足すだけなので、戻す必要が出たときは v12 のアプリでもデータは読める（この表だけが無視される）。
         */
        /**
         * v15 → v16：誤って作られた索引を落とす（D-068）。
         *
         * 以前の 11 → 12 が `report_entries(day)` に索引を作っていた。
         * エンティティは宣言していないので、付いたままだと Room の照合に落ちる。
         * 付いていなければ何もしない（新しく入れた端末はこちら）。
         */
        /**
         * v16 → v17：取り込み 1 回分の記録と、インストールの一覧を追加（D-072）。
         *
         * 既にある取り込みは `import_records` から batchId・時刻・件数を拾って埋める。
         * **`installId` は空にする**。当時は記録していないので、どのインストールが入れたのか
         * 分からないため。推測して自分の印を入れると、後で端末をまたいで集めたときに
         * 嘘の出どころになる。画面では「不明（この機能より前）」と出す。
         */
        /** v17 → v18：SMS の転送ルールと記録を追加（D-074）。 */
        /**
         * v18 → v19：転送ルールに「何を転送するか」を足す（D-076）。
         * 既にあるルールは**届いた SMS 向け**として扱う（それしか無かったため）。
         */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `forward_rules` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'sms'")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `forward_rules` (" +
                        "`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `enabled` INTEGER NOT NULL, " +
                        "`senderPattern` TEXT NOT NULL, `keyword` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`destination` TEXT NOT NULL, `template` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_forward_rules_sortOrder` ON `forward_rules` (`sortOrder`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `forward_log` (" +
                        "`id` INTEGER NOT NULL, `at` INTEGER NOT NULL, `sender` TEXT NOT NULL, `body` TEXT NOT NULL, " +
                        "`ruleName` TEXT NOT NULL, `destination` TEXT NOT NULL, `forwarded` INTEGER NOT NULL, " +
                        "`note` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_forward_log_at` ON `forward_log` (`at`)")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `import_batches` (" +
                        "`batchId` TEXT NOT NULL, `installId` TEXT NOT NULL, `installLabel` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `sourceName` TEXT NOT NULL, `rowCount` INTEGER NOT NULL, " +
                        "`appVersion` TEXT NOT NULL, PRIMARY KEY(`batchId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_installId` ON `import_batches` (`installId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_createdAt` ON `import_batches` (`createdAt`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `install_records` (" +
                        "`installId` TEXT NOT NULL, `label` TEXT NOT NULL, `firstSeenAt` INTEGER NOT NULL, " +
                        "`lastSeenAt` INTEGER NOT NULL, `isSelf` INTEGER NOT NULL, PRIMARY KEY(`installId`))",
                )
                // 端末の電話帳に入れた分（import_records）から埋める
                db.execSQL(
                    "INSERT OR IGNORE INTO `import_batches` (`batchId`, `installId`, `installLabel`, `createdAt`, `sourceName`, `rowCount`, `appVersion`) " +
                        "SELECT `batchId`, '', '', MIN(`createdAt`), '', COUNT(*), '' FROM `import_records` GROUP BY `batchId`",
                )
                // アプリの中だけに入れた分（app_contacts）から埋める
                db.execSQL(
                    "INSERT OR IGNORE INTO `import_batches` (`batchId`, `installId`, `installLabel`, `createdAt`, `sourceName`, `rowCount`, `appVersion`) " +
                        "SELECT `batchId`, '', '', MIN(`createdAt`), '', COUNT(*), '' FROM `app_contacts` WHERE `batchId` <> '' GROUP BY `batchId`",
                )
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS `index_report_entries_day`")
            }
        }

        /**
         * v14 → v15：操作ログの時刻に索引を付ける（D-067）。
         *
         * 操作ログは増え続ける一方で索引が無く、新しい順に取り出すたびに全部を並べ替えていた。
         * 使い込むほど重くなっていたので索引を足す。中身は触らない。
         */
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_events_at` ON `audit_events` (`at`)")
            }
        }

        /** v13 → v14：エラーの記録（D-065）。既存の表には触らない。 */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `error_events` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`at` INTEGER NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "`level` TEXT NOT NULL, " +
                        "`message` TEXT NOT NULL, " +
                        "`detail` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_error_events_at` ON `error_events` (`at`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS callbacks (" +
                        "id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                        "contactId INTEGER, callEventId INTEGER, " +
                        "name TEXT NOT NULL, number TEXT NOT NULL, scheduledAt INTEGER NOT NULL, " +
                        "note TEXT NOT NULL, status TEXT NOT NULL, resultText TEXT NOT NULL, " +
                        "snoozeCount INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, doneAt INTEGER)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_callbacks_scheduledAt ON callbacks (scheduledAt)")
            }
        }

        /** 人が直したフリガナの列を足す（D-037）。 */
        /** v12：日報（D-053）。`report_entries` と `report_tags` を足す。既存のデータはそのまま。 */
        /**
         * v11 → v12：日報の表（D-068 で修正）。
         *
         * **以前はここで `report_entries(day)` に索引を作っていたが、それが誤りだった。**
         * `ReportEntry` はこの索引を宣言していないので、Room が起動時の照合で食い違いを見つけ、
         * 例外を投げて版の更新も巻き戻る。結果として**起動のたびに同じ失敗を繰り返し、
         * v11 のまま開けなくなる**（2026-12-28 の実機報告の原因）。索引を作るのをやめた。
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS report_entries (" +
                        "id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                        "day TEXT NOT NULL, section TEXT NOT NULL, name TEXT NOT NULL, " +
                        "tags TEXT NOT NULL, position INTEGER NOT NULL, updatedAt INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS report_tags (" +
                        "id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                        "section TEXT NOT NULL, label TEXT NOT NULL, position INTEGER NOT NULL)",
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `contact_meta` ADD COLUMN `furigana` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** @param name file の名前。検査から別の名前を使うためだけに開けてある。 */
        fun create(context: Context, inMemory: Boolean = false, name: String = NAME): AppDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            } else {
                Room.databaseBuilder(context, AppDatabase::class.java, name)
            }
            return builder.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19).build()
        }
    }
}
