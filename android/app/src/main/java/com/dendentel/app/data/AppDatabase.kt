package com.dendentel.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GroupEntity::class,
        GroupMember::class,
        ContactMeta::class,
        TemplateEntity::class,
        CallEvent::class,
        MessageEvent::class,
        AuditEvent::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun groups(): GroupDao
    abstract fun contactMeta(): ContactMetaDao
    abstract fun templates(): TemplateDao
    abstract fun calls(): CallEventDao
    abstract fun messages(): MessageEventDao
    abstract fun audit(): AuditDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): AppDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            } else {
                Room.databaseBuilder(context, AppDatabase::class.java, "dendentel.db")
            }
            return builder.build()
        }
    }
}
