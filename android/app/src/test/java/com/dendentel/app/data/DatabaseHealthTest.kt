package com.dendentel.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * データベースの健康診断の判断（D-068）。
 * ここが狂うと、直すべきときに直さない／直さなくていいときに重い処理を走らせることになる。
 */
class DatabaseHealthTest {

    @Test
    fun trimsOnlyWhenThereAreTooManyRecords() {
        assertFalse("ふだんは触らない", DatabaseHealth.needsTrim(0))
        assertFalse(DatabaseHealth.needsTrim(DatabaseHealth.TRIM_OVER))
        assertTrue("増えすぎたら刈り込む", DatabaseHealth.needsTrim(DatabaseHealth.TRIM_OVER + 1))
        assertTrue(DatabaseHealth.needsTrim(50_000))
    }

    @Test
    fun shrinksTheFileOnlyAfterTrimmingAndOnlyWhenItIsBig() {
        // 縮める処理は file を作り直すので、意味があるときだけ
        assertFalse("刈り込んでいなければ縮めない", DatabaseHealth.needsVacuum(100L * 1024 * 1024, trimmed = false))
        assertFalse("小さければ縮めない", DatabaseHealth.needsVacuum(1024, trimmed = true))
        assertTrue(DatabaseHealth.needsVacuum(DatabaseHealth.VACUUM_OVER + 1, trimmed = true))
    }

    @Test
    fun keepsEnoughRecordsToBeUseful() {
        assertTrue("刈り込んだあとも見られる件数を残す", DatabaseHealth.KEEP_ERRORS >= 100)
        assertTrue("残す件数より多くなってから刈り込む", DatabaseHealth.TRIM_OVER > DatabaseHealth.KEEP_ERRORS)
    }

    @Test
    fun showsTheSizeInWordsPeopleRead() {
        assertEquals("512 バイト", DatabaseHealth.readableSize(512))
        assertEquals("2 KB", DatabaseHealth.readableSize(2 * 1024))
        assertEquals("300 MB", DatabaseHealth.readableSize(300L * 1024 * 1024))
        assertEquals("1.5 GB", DatabaseHealth.readableSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
