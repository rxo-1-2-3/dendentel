package com.dendentel.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.dendentel.app.data.dao.CallEventDao
import com.dendentel.app.data.dao.ContactDao
import com.dendentel.app.data.dao.GroupDao
import com.dendentel.app.data.dao.PresetDao
import com.dendentel.app.data.dao.TagDao
import com.dendentel.app.data.dao.TemplateDao
import com.dendentel.app.data.entity.CallEvent
import com.dendentel.app.data.entity.Contact
import com.dendentel.app.data.entity.ContactGroupCrossRef
import com.dendentel.app.data.entity.ContactTagCrossRef
import com.dendentel.app.data.entity.GroupEntity
import com.dendentel.app.data.entity.PhoneNumber
import com.dendentel.app.data.entity.PresetEntity
import com.dendentel.app.data.entity.Tag
import com.dendentel.app.data.entity.Template

@Database(
    entities = [
        Contact::class,
        PhoneNumber::class,
        GroupEntity::class,
        ContactGroupCrossRef::class,
        Tag::class,
        ContactTagCrossRef::class,
        CallEvent::class,
        Template::class,
        PresetEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun groupDao(): GroupDao
    abstract fun tagDao(): TagDao
    abstract fun callEventDao(): CallEventDao
    abstract fun templateDao(): TemplateDao
    abstract fun presetDao(): PresetDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "dendentel.db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
