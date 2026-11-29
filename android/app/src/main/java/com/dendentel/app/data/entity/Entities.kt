package com.dendentel.app.data.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** 連絡先（TBL-01）。端末ローカルの独自DB。 */
@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val phoneticName: String = "",
    val company: String = "",
    val department: String = "",
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 連絡先の電話番号（複数可・TBL-02）。 */
@Entity(
    tableName = "phone_numbers",
    foreignKeys = [ForeignKey(
        entity = Contact::class,
        parentColumns = ["id"],
        childColumns = ["contactId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("contactId")],
)
data class PhoneNumber(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long,
    val number: String,
    val label: String = "携帯",
)

/** グループ（TBL-03）。 */
@Entity(tableName = "groups", indices = [Index(value = ["name"], unique = true)])
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

/** 連絡先×グループ（TBL-04）。 */
@Entity(tableName = "contact_group", primaryKeys = ["contactId", "groupId"], indices = [Index("groupId")])
data class ContactGroupCrossRef(
    val contactId: Long,
    val groupId: Long,
)

/** タグ。 */
@Entity(tableName = "tags", indices = [Index(value = ["name"], unique = true)])
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

/** 連絡先×タグ。 */
@Entity(tableName = "contact_tag", primaryKeys = ["contactId", "tagId"], indices = [Index("tagId")])
data class ContactTagCrossRef(
    val contactId: Long,
    val tagId: Long,
)

/**
 * 発着信イベント（TBL-05）。G1 では isMock=true のテスト用データのみ。
 * 実発信・実着信は未実装（実データと明確に区別）。
 */
@Entity(tableName = "call_events", indices = [Index("startedAt")])
data class CallEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long? = null,
    val number: String,
    val direction: String,   // "OUT"=発信 / "IN"=着信
    val startedAt: Long,
    val endedAt: Long,
    val result: String,      // "ANSWERED","MISSED","FAILED","UNKNOWN"
    val line: String = "",
    val durationSec: Int = 0,
    val isMock: Boolean = true,
)

/** テンプレート（TBL-07）。 */
@Entity(tableName = "templates")
data class Template(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long? = null,
    val title: String,
    val body: String,
)

/** セット/プリセット（TBL-08）。config は将来の設定JSON。 */
@Entity(tableName = "presets")
data class PresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val config: String = "",
)

/** 連絡先＋電話番号（表示用）。 */
data class ContactWithNumbers(
    @Embedded val contact: Contact,
    @Relation(parentColumn = "id", entityColumn = "contactId")
    val numbers: List<PhoneNumber>,
)
