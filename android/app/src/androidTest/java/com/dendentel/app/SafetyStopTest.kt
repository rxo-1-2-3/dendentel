package com.dendentel.app

import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.ContactMeta
import com.dendentel.app.data.Consent
import com.dendentel.app.telephony.CallGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 安全停止の試験（POC-005・POC-019）。エミュレーターで実行する。**実際の発信は行わない。**
 *
 * - POC-005「停止後の新規発信なし」：テストモードで自動発信を始め、停止したあと発信間隔より長く待っても
 *   新しい記録が 1 件も増えないことを確かめる。
 * - POC-019「権限取消時停止」：`CALL_PHONE` を取り消した状態で実発信モードにし、発信そのものに進まず
 *   停止することを確かめる。**発信の直前で止まることの確認なので、権限が付いていたらテストを失敗させて中断する**
 *   （万一の実発信を避けるため。AGENTS.md §6）。
 *
 * 番号は 090-0000-… を使う。[事実] 番号計画では 070/080/090 の C コードに 0 は使われないため
 * （総務省「電気通信番号制度」<https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/index.html> 確認日 2026-12-09）、
 * 実在の相手につながることがない。
 */
@RunWith(AndroidJUnit4::class)
class SafetyStopTest {

    private val container get() = ApplicationProvider.getApplicationContext<CommunicationApp>().container
    private val context get() = ApplicationProvider.getApplicationContext<CommunicationApp>()

    private val targets = listOf(
        AutomationPolicy.Target(900001L, "StopTestOne", "SampleCorp", "09000009001"),
        AutomationPolicy.Target(900002L, "StopTestTwo", "SampleCorp", "09000009002"),
        AutomationPolicy.Target(900003L, "StopTestThree", "SampleCorp", "09000009003"),
    )

    private fun shell(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** この試験で作った記録だけを数える。 */
    private fun recordCount(): Int = runBlocking {
        targets.sumOf { container.db.calls().byPerson(it.contactId, it.number).size }
    }

    private fun session(): AutoDialController.Session? = container.autoDial.session.value

    private fun waitFor(what: String, timeoutMs: Long = 20_000, condition: () -> Boolean) = runBlocking {
        try {
            withTimeout(timeoutMs) { while (!condition()) delay(100) }
        } catch (e: Exception) {
            throw AssertionError("待ち合わせ失敗: $what（phase=${session()?.phase} message=${session()?.message} 記録=${recordCount()}）", e)
        }
    }

    @Before
    fun setUp() = runBlocking {
        // 発信間隔は短くして待ち時間を減らす。テストモードで始める（POC-019 の中だけ実発信モードにする）。
        container.settings.update { it.copy(testMode = true, intervalSec = 5) }
        container.autoDial.stop("試験開始前のリセット")
        container.autoDial.clear()
        // 連絡許可あり（proceedToCall の直前の再判定で対象から外れないようにする）
        targets.forEach { container.db.contactMeta().upsert(ContactMeta(it.contactId, consent = Consent.ALLOWED)) }
        // 前の実行で残った記録を消す（記録の増減で判定するため）
        targets.forEach { t ->
            container.db.calls().byPerson(t.contactId, t.number).forEach { e ->
                container.db.calls().update(e.copy(number = "cleared-${e.id}", contactId = null))
            }
        }
    }

    @After
    fun tearDown() {
        container.autoDial.stop("試験終了")
        container.autoDial.clear()
        container.settings.update { it.copy(testMode = true) }
    }

    /** POC-005：停止したら、発信間隔が過ぎても次の相手に進まない。 */
    @Test
    fun poc005_noNewCallAfterStop() {
        assertTrue("テストモードで実行すること", container.settings.current.testMode)
        container.autoDial.start("POC-005", targets, line = null, smsPlan = null)
        waitFor("1 件目の記録と結果入力") { session()?.phase == AutoDialController.Phase.AWAITING_RESULT && recordCount() == 1 }

        container.autoDial.stop("POC-005 の停止操作")
        waitFor("停止") { session()?.phase == AutoDialController.Phase.STOPPED }

        // 停止時、記録中だった 1 件は「取消」になる（実発信なら通話を切らずに記録だけ閉じる）
        waitFor("記録中の 1 件が取消になる") {
            runBlocking { container.db.calls().byPerson(targets[0].contactId, targets[0].number) }
                .any { it.result == CallResult.CANCELLED }
        }

        // 発信間隔（5 秒）より長く待っても、2 件目に進まない
        runBlocking { delay(9_000) }
        assertEquals("停止後に記録が増えた", 1, recordCount())
        assertEquals(AutoDialController.Phase.STOPPED, session()?.phase)

        // 停止後に結果を入れても、次の相手に進まない
        container.autoDial.submitResult(CallResult.NO_ANSWER, "POC-005", callNextNow = true)
        runBlocking { delay(3_000) }
        assertEquals("停止後の結果入力で発信が再開した", 1, recordCount())
        assertEquals(AutoDialController.Phase.STOPPED, session()?.phase)
    }

    /** POC-019：電話をかける権限がない状態では、実発信モードでも発信に進まずに停止する。 */
    @Test
    fun poc019_stopsWhenCallPermissionIsRevoked() {
        shell("pm revoke ${context.packageName} android.permission.CALL_PHONE")
        // 権限が付いていたら実発信の恐れがあるため、ここで中断する（AGENTS.md §6）
        assertFalse(
            "CALL_PHONE が付与されている。実発信の恐れがあるため中断する",
            CallGateway.hasCallPermission(context),
        )

        container.settings.update { it.copy(testMode = false) }
        assertFalse(container.settings.current.testMode)

        container.autoDial.start("POC-019", targets, line = null, smsPlan = null)
        waitFor("権限がないため停止") { session()?.phase == AutoDialController.Phase.STOPPED }

        val message = session()?.message.orEmpty()
        assertTrue("停止の理由が権限であること（実際：$message）", message.contains("権限"))
        assertEquals("権限がないのに記録が作られた", 0, recordCount())
    }
}
