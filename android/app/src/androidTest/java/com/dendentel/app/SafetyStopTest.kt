package com.dendentel.app

import android.Manifest
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.Consent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

/**
 * 安全側の動作のエミュレーターテスト（非発信・テストモード）。
 *
 * - POC-005：停止したあとに新しい発信が起きないこと。
 * - POC-019：「電話をかける」権限がないとき、実発信モードでは開始できないこと。
 *
 * CALL_PHONE・SEND_SMS は**付与しない**ので、このテストから実際の発信・送信は起きない。
 * 番号はすべて架空。
 */
@RunWith(AndroidJUnit4::class)
class SafetyStopTest {

    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_PHONE_STATE))
        .around(compose)

    private val container get() = ApplicationProvider.getApplicationContext<CommunicationApp>().container

    @Before
    fun setUp() = runBlocking {
        container.settings.update { it.copy(testMode = true, intervalSec = 10) }
        container.autoDial.stop("テスト開始前のリセット")
        compose.waitForIdle()
        container.autoDial.clear()
        // 自動発信は発信の直前にも連絡許可を見るので（拒否リストの変更に追従するため）、
        // この架空の連絡先に「許可あり」を入れておく。
        listOf(900001L, 900002L, 900003L).forEach { id ->
            container.db.contactMeta().upsert(com.dendentel.app.data.ContactMeta(contactId = id, consent = Consent.ALLOWED))
        }
    }

    @After
    fun tearDown() {
        container.autoDial.stop("テスト終了")
        container.settings.update { it.copy(testMode = true) }
    }

    private fun targets() = AutomationPolicy.buildTargets(
        listOf(
            AutomationPolicy.Candidate(900001, "StopTestA", "", "09000000011", Consent.ALLOWED),
            AutomationPolicy.Candidate(900002, "StopTestB", "", "09000000012", Consent.ALLOWED),
            AutomationPolicy.Candidate(900003, "StopTestC", "", "09000000013", Consent.ALLOWED),
        )
    )

    /** POC-005：停止したら、発信間隔を過ぎても次の相手に発信しない。 */
    @Test
    fun poc005_noNewCallAfterStop() = runBlocking {
        val before = container.db.calls().observeRecent(500).first().size
        container.autoDial.start("停止テスト", targets(), line = null, smsPlan = null)
        compose.waitUntil(60_000) {
            val v = container.autoDial.session.value
            v?.phase == AutoDialController.Phase.AWAITING_RESULT && v.current?.name == "StopTestA"
        }
        // 1 件目の結果を入れると、発信間隔（10 秒）を待つ状態になる。その待機中に停止する。
        container.autoDial.submitResult(com.dendentel.app.data.CallResult.NO_ANSWER, "")
        compose.waitUntil(60_000) { container.autoDial.session.value?.phase == AutoDialController.Phase.WAITING }
        container.autoDial.stop("POC-005 の確認")
        // 停止も別のコルーチンで動くので、止まったことを確かめてから数える
        compose.waitUntil(30_000) { container.autoDial.session.value?.phase == AutoDialController.Phase.STOPPED }
        val afterStop = container.db.calls().observeRecent(500).first().size

        // 発信間隔の 2.5 倍待っても記録が増えない＝新しい発信が起きていない
        Thread.sleep(25_000)
        val after = container.db.calls().observeRecent(500).first()
        assertEquals("停止後に新しい発信の記録が増えた", afterStop, after.size)
        assertEquals(AutoDialController.Phase.STOPPED, container.autoDial.session.value?.phase)
        assertTrue("テストの記録が残っている", after.size > before)
        assertTrue("実発信の記録がない", after.none { it.method == CallMethod.CALL })
        assertFalse("2 件目に進んでいる", after.any { it.contactName == "StopTestB" })
    }

    /** POC-005（続き）：停止した後は、同じセッションを再開できない（新しく開始し直す必要がある）。 */
    @Test
    fun poc005_cannotResumeStoppedSession() = runBlocking {
        container.autoDial.start("停止テスト2", targets(), line = null, smsPlan = null)
        compose.waitUntil(60_000) { container.autoDial.session.value?.phase == AutoDialController.Phase.AWAITING_RESULT }
        container.autoDial.stop("POC-005 の確認")
        compose.waitUntil(30_000) { container.autoDial.session.value?.phase == AutoDialController.Phase.STOPPED }
        val count = container.db.calls().observeRecent(500).first().size
        // 停止中に結果を入れても、次の発信は起きない
        container.autoDial.submitResult(com.dendentel.app.data.CallResult.NO_ANSWER, "")
        Thread.sleep(25_000)
        assertEquals("停止後に発信が起きた", count, container.db.calls().observeRecent(500).first().size)
        assertEquals(AutoDialController.Phase.STOPPED, container.autoDial.session.value?.phase)
    }

    /**
     * POC-019：「電話をかける」権限がないときは、実発信モードで開始ボタンを出さない。
     * CALL_PHONE は付与していないので、この状態から発信は起こらない。確認後すぐテストモードに戻す。
     */
    @Test
    fun poc019_realModeIsBlockedWithoutCallPermission() {
        container.settings.update { it.copy(testMode = false) }
        try {
            compose.onNodeWithTag("tab_AUTO").performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasText("実発信には「電話をかける」権限", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            assertTrue(
                "権限がないのに開始ボタンが出ている",
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("auto_start")).fetchSemanticsNodes().isEmpty(),
            )
            compose.onAllNodes(hasText("権限を許可する")).fetchSemanticsNodes().isNotEmpty().let {
                assertTrue("「権限を許可する」が出ていない", it)
            }
        } finally {
            container.settings.update { it.copy(testMode = true) }
        }
    }
}
