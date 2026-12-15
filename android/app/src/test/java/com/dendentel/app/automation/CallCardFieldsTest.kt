package com.dendentel.app.automation

import com.dendentel.app.automation.CallCardFields.Field
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自動発信の画面に出す項目（D-047）の単体テスト。 */
class CallCardFieldsTest {

    @Test
    fun noSettingMeansTheSameScreenAsBefore() {
        // 既定の動作を変えないため、未設定は v0.9.17 までと同じ並び
        assertEquals(CallCardFields.DEFAULT, CallCardFields.parse(""))
        assertEquals(CallCardFields.DEFAULT, CallCardFields.parse("   "))
    }

    @Test
    fun savesAndReadsBackTheOrder() {
        val fields = listOf(Field.MEMO, Field.LAST_CALL, Field.COMPANY)
        val spec = CallCardFields.spec(fields)
        assertEquals("memo,lastCall,company", spec)
        assertEquals(fields, CallCardFields.parse(spec))
    }

    @Test
    fun everythingOffIsNotTheSameAsUnset() {
        // 空文字は「未設定」なので、全部外した状態は別の文字で表す
        assertEquals(CallCardFields.NONE, CallCardFields.spec(emptyList()))
        assertTrue(CallCardFields.parse(CallCardFields.NONE).isEmpty())
    }

    @Test
    fun dropsUnknownKeysAndDuplicates() {
        assertEquals(listOf(Field.MEMO, Field.LINE), CallCardFields.parse("memo,nope,memo, line "))
    }

    @Test
    fun togglingAddsToTheEndAndRemoves() {
        val base = listOf(Field.COMPANY, Field.LINE)
        assertEquals(listOf(Field.COMPANY, Field.LINE, Field.MEMO), CallCardFields.toggle(base, Field.MEMO))
        assertEquals(listOf(Field.LINE), CallCardFields.toggle(base, Field.COMPANY))
    }

    @Test
    fun movingSwapsWithTheNeighbourAndStopsAtTheEnds() {
        val base = listOf(Field.COMPANY, Field.MEMO, Field.LINE)
        assertEquals(listOf(Field.MEMO, Field.COMPANY, Field.LINE), CallCardFields.move(base, Field.MEMO, up = true))
        assertEquals(listOf(Field.COMPANY, Field.LINE, Field.MEMO), CallCardFields.move(base, Field.MEMO, up = false))
        // 端では何も変えない
        assertEquals(base, CallCardFields.move(base, Field.COMPANY, up = true))
        assertEquals(base, CallCardFields.move(base, Field.LINE, up = false))
        // 出していない項目は動かせない
        assertEquals(base, CallCardFields.move(base, Field.TAGS, up = true))
    }

    @Test
    fun unusedIsEverythingNotShown() {
        val shown = listOf(Field.COMPANY, Field.LINE)
        val rest = CallCardFields.unused(shown)
        assertFalse(Field.COMPANY in rest)
        assertEquals(Field.entries.size - shown.size, rest.size)
    }

    @Test
    fun theKeysNeverChangeBecauseTheyAreSaved() {
        // 設定に保存している名前なので、変えると人の設定が消える
        assertEquals(
            listOf(
                "customerId", "email", "furigana", "screening", "company", "info",
                "memo", "tags", "consent", "group", "lastCall", "next", "line",
            ),
            Field.entries.map { it.key },
        )
    }
}
