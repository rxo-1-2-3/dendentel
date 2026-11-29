package com.dendentel.app.data.repo

import com.dendentel.app.data.dao.ContactDao
import com.dendentel.app.data.dao.GroupDao
import com.dendentel.app.data.dao.TagDao
import com.dendentel.app.data.entity.Contact
import com.dendentel.app.data.entity.ContactGroupCrossRef
import com.dendentel.app.data.entity.ContactTagCrossRef
import com.dendentel.app.data.entity.ContactWithNumbers
import com.dendentel.app.data.entity.GroupEntity
import com.dendentel.app.data.entity.PhoneNumber
import com.dendentel.app.data.entity.Tag
import kotlinx.coroutines.flow.Flow

/** 電話帳機能（F01-F03）のデータ操作を集約。 */
class ContactRepository(
    private val contactDao: ContactDao,
    private val groupDao: GroupDao,
    private val tagDao: TagDao,
) {
    fun observeContacts(query: String): Flow<List<ContactWithNumbers>> =
        if (query.isBlank()) contactDao.observeAll() else contactDao.search(query.trim())

    fun observeContact(id: Long): Flow<ContactWithNumbers?> = contactDao.observeById(id)

    suspend fun getContact(id: Long): ContactWithNumbers? = contactDao.getById(id)

    suspend fun contactCount(): Int = contactDao.count()

    /** 連絡先＋複数番号を保存（新規/更新）。番号は置き換え。戻り値は連絡先ID。 */
    suspend fun saveContact(contact: Contact, numbers: List<String>): Long {
        val now = System.currentTimeMillis()
        val id = if (contact.id == 0L) {
            contactDao.insert(contact.copy(createdAt = now, updatedAt = now))
        } else {
            contactDao.update(contact.copy(updatedAt = now))
            contact.id
        }
        contactDao.deleteNumbersOf(id)
        numbers.map { it.trim() }.filter { it.isNotEmpty() }.forEach { num ->
            contactDao.insertNumber(PhoneNumber(contactId = id, number = num))
        }
        return id
    }

    suspend fun deleteContact(contact: Contact) = contactDao.delete(contact)

    suspend fun setFavorite(id: Long, favorite: Boolean) = contactDao.setFavorite(id, favorite)

    // グループ
    fun observeGroups(): Flow<List<GroupEntity>> = groupDao.observeAll()
    suspend fun addGroup(name: String): Long = groupDao.insert(GroupEntity(name = name.trim()))
    suspend fun deleteGroup(group: GroupEntity) = groupDao.delete(group)
    suspend fun assignGroup(contactId: Long, groupId: Long) =
        groupDao.link(ContactGroupCrossRef(contactId, groupId))
    suspend fun unassignGroup(contactId: Long, groupId: Long) =
        groupDao.unlink(ContactGroupCrossRef(contactId, groupId))
    suspend fun groupIdsOf(contactId: Long): List<Long> = groupDao.groupIdsOf(contactId)

    // タグ
    fun observeTags(): Flow<List<Tag>> = tagDao.observeAll()
    suspend fun addTag(name: String): Long = tagDao.insert(Tag(name = name.trim()))
    suspend fun deleteTag(tag: Tag) = tagDao.delete(tag)
    suspend fun assignTag(contactId: Long, tagId: Long) =
        tagDao.link(ContactTagCrossRef(contactId, tagId))
    suspend fun unassignTag(contactId: Long, tagId: Long) =
        tagDao.unlink(ContactTagCrossRef(contactId, tagId))
}
