package com.dendentel.app.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.dendentel.app.data.entity.CallEvent
import com.dendentel.app.data.entity.Contact
import com.dendentel.app.data.entity.ContactGroupCrossRef
import com.dendentel.app.data.entity.ContactTagCrossRef
import com.dendentel.app.data.entity.ContactWithNumbers
import com.dendentel.app.data.entity.GroupEntity
import com.dendentel.app.data.entity.PhoneNumber
import com.dendentel.app.data.entity.PresetEntity
import com.dendentel.app.data.entity.Tag
import com.dendentel.app.data.entity.Template
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Transaction
    @Query("SELECT * FROM contacts ORDER BY isFavorite DESC, displayName")
    fun observeAll(): Flow<List<ContactWithNumbers>>

    @Transaction
    @Query(
        "SELECT * FROM contacts WHERE displayName LIKE '%' || :q || '%' " +
            "OR phoneticName LIKE '%' || :q || '%' OR company LIKE '%' || :q || '%' " +
            "OR id IN (SELECT contactId FROM phone_numbers WHERE number LIKE '%' || :q || '%') " +
            "ORDER BY isFavorite DESC, displayName",
    )
    fun search(q: String): Flow<List<ContactWithNumbers>>

    @Transaction
    @Query("SELECT * FROM contacts WHERE id = :id")
    fun observeById(id: Long): Flow<ContactWithNumbers?>

    @Transaction
    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun getById(id: Long): ContactWithNumbers?

    @Insert
    suspend fun insert(contact: Contact): Long

    @Update
    suspend fun update(contact: Contact)

    @Delete
    suspend fun delete(contact: Contact)

    @Query("UPDATE contacts SET isFavorite = :fav, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean, now: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM contacts")
    suspend fun count(): Int

    // 電話番号
    @Insert
    suspend fun insertNumber(number: PhoneNumber): Long

    @Query("DELETE FROM phone_numbers WHERE contactId = :contactId")
    suspend fun deleteNumbersOf(contactId: Long)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups ORDER BY name")
    fun observeAll(): Flow<List<GroupEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(group: GroupEntity): Long

    @Delete
    suspend fun delete(group: GroupEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun link(ref: ContactGroupCrossRef)

    @Delete
    suspend fun unlink(ref: ContactGroupCrossRef)

    @Query("SELECT groupId FROM contact_group WHERE contactId = :contactId")
    suspend fun groupIdsOf(contactId: Long): List<Long>
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY name")
    fun observeAll(): Flow<List<Tag>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: Tag): Long

    @Delete
    suspend fun delete(tag: Tag)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun link(ref: ContactTagCrossRef)

    @Delete
    suspend fun unlink(ref: ContactTagCrossRef)

    @Query("SELECT tagId FROM contact_tag WHERE contactId = :contactId")
    suspend fun tagIdsOf(contactId: Long): List<Long>
}

@Dao
interface CallEventDao {
    @Query("SELECT * FROM call_events ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<CallEvent>>

    @Insert
    suspend fun insert(event: CallEvent): Long

    @Query("SELECT COUNT(*) FROM call_events WHERE direction = :dir AND startedAt >= :from AND startedAt < :to")
    suspend fun countBetween(dir: String, from: Long, to: Long): Int

    @Query("SELECT COUNT(*) FROM call_events")
    suspend fun count(): Int
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY title")
    fun observeAll(): Flow<List<Template>>

    @Insert
    suspend fun insert(template: Template): Long

    @Update
    suspend fun update(template: Template)

    @Delete
    suspend fun delete(template: Template)
}

@Dao
interface PresetDao {
    @Query("SELECT * FROM presets ORDER BY name")
    fun observeAll(): Flow<List<PresetEntity>>

    @Insert
    suspend fun insert(preset: PresetEntity): Long

    @Delete
    suspend fun delete(preset: PresetEntity)
}
