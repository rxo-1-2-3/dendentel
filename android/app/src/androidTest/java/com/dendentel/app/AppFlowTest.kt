package com.dendentel.app

import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.MessageMethod
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.io.FileInputStream

/**
 * エミュレーター上の画面テスト（非発信・テストモードのみ）。
 * 架空の連絡先（番号も架空）をエミュレーターに登録して、主要な流れを確認する。
 * 実際の発信・SMS 送信は行わない（テストモード固定、CALL_PHONE / SEND_SMS は付与しない）。
 */
@RunWith(AndroidJUnit4::class)
class AppFlowTest {

    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE))
        .around(compose)

    private val container get() = ApplicationProvider.getApplicationContext<CommunicationApp>().container

    companion object {
        private fun shell(cmd: String): String {
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
            return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
        }

        private fun addContact(name: String, number: String, company: String?) {
            shell("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:")
            val out = shell("content query --uri content://com.android.contacts/raw_contacts --projection _id --sort _id")
            val id = Regex("_id=(\\d+)").findAll(out).map { it.groupValues[1].toLong() }.maxOrNull() ?: error("raw contact not created: $out")
            shell("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:$name")
            shell("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$number --bind data2:i:2")
            if (company != null) {
                shell("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/organization --bind data1:s:$company")
            }
        }

        @JvmStatic
        @BeforeClass
        fun seedContacts() {
            val existing = shell("content query --uri content://com.android.contacts/data --projection data1")
            if (!existing.contains("TestTaro")) {
                addContact("TestTaro", "09000000001", "SampleCorp")
                addContact("TestHanako", "08000000002", null)
                addContact("TestEmergency", "110", null)
            }
            shell("mkdir -p /sdcard/Pictures/dendentel")
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        shell("screencap -p /sdcard/Pictures/dendentel/$name.png")
    }

    private fun waitText(text: String, substring: Boolean = false, timeout: Long = 15_000) {
        compose.waitUntil(timeout) {
            compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitTag(tag: String, timeout: Long = 15_000) {
        compose.waitUntil(timeout) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Before
    fun setUp() {
        // テストモード固定・時間帯は終日・間隔最小（CI の時刻に依存させない）
        container.settings.update { it.copy(testMode = true, windowStartHour = 0, windowEndHour = 24, intervalSec = 5) }
        container.autoDial.stop("テスト開始前のリセット")
        compose.waitForIdle()
        container.autoDial.clear()
    }

    @Test
    fun testModeFlow_contactsGroupTemplateAutoDialAndHistory() {
        // 1. テストモード表示
        waitText("テストモード：実際の発信・SMS 送信はしません")
        compose.onNodeWithText("テストモード：実際の発信・SMS 送信はしません").assertIsDisplayed()
        screenshot("01_home")

        // 2. 管理：テンプレートとグループを作成
        compose.onNodeWithTag("tab_MANAGE").performClick()
        compose.onNodeWithTag("manage_1").performClick()
        compose.onNodeWithTag("template_new").performClick()
        compose.onNodeWithTag("template_name").performTextInput("不在連絡")
        compose.onNodeWithTag("template_body").performTextInput("{会社} {名前}様 先ほどお電話しました。")
        compose.onNodeWithTag("template_save").performClick()
        waitText("不在連絡")
        compose.onNodeWithTag("manage_0").performClick()
        compose.onNodeWithTag("group_name").performTextInput("テスト顧客")
        compose.onNodeWithTag("group_add").performClick()
        waitText("テスト顧客")
        compose.onNodeWithText("不在連絡").performClick() // グループにテンプレートを設定
        screenshot("02_groups")

        // 3. 電話帳：架空の連絡先が表示される。連絡許可とグループを設定
        compose.onNodeWithTag("tab_CONTACTS").performClick()
        waitText("TestTaro")
        screenshot("03_contacts")
        for (name in listOf("TestTaro", "TestEmergency")) {
            compose.onNodeWithText(name).performClick()
            waitTag("consent_ALLOWED")
            compose.onNodeWithTag("consent_ALLOWED").performScrollTo().performClick()
            compose.onNodeWithText("テスト顧客").performScrollTo().performClick()
            if (name == "TestTaro") screenshot("04_contact_detail")
            compose.onNodeWithText("← 一覧に戻る").performScrollTo().performClick()
            waitText("TestHanako")
        }

        // 4. 自動発信（テストモード）：緊急番号は除外され、対象は 1 件
        compose.onNodeWithTag("tab_AUTO").performClick()
        waitText("テスト顧客")
        compose.onNodeWithText("テスト顧客").performClick()
        waitText("対象 1 件", substring = true)
        waitText("緊急通報番号のため除外")
        compose.onNodeWithTag("sms_on_no_answer").performScrollTo().performClick()
        screenshot("05_auto_setup")
        compose.onNodeWithTag("auto_start").performScrollTo().performClick()
        waitText("開始する")
        screenshot("06_auto_confirm")
        compose.onNodeWithText("開始する").performClick()
        waitTag("result_NO_ANSWER")
        screenshot("07_auto_result")
        compose.onNodeWithTag("result_NO_ANSWER").performScrollTo().performClick()
        waitText("前回の自動発信は完了しました")
        screenshot("08_auto_finished")

        // 5. 記録の確認：発信は全てテスト（未発信）
        runBlocking {
            val calls = container.db.calls().observeRecent(100).first()
            assertTrue("自動発信の記録がある", calls.isNotEmpty())
            assertTrue("実発信の記録がない", calls.none { it.method == CallMethod.CALL })
            assertEquals("TestTaro", calls.first().contactName)
            val msgs = container.db.messages().observeRecent(100).first()
            assertTrue("実送信の記録がない", msgs.none { it.actualMethod == MessageMethod.SMS })
            assertTrue("不在時 SMS はテストとして記録", msgs.any { it.actualMethod == MessageMethod.TEST && it.body == "SampleCorp TestTaro様 先ほどお電話しました。" })
        }

        // 6. 履歴・未対応機能の表示
        compose.onNodeWithTag("tab_HISTORY").performClick()
        waitText("TestTaro", substring = true)
        screenshot("09_history")
        compose.onNodeWithTag("tab_MANAGE").performClick()
        compose.onNodeWithTag("manage_3").performClick()
        waitText("RCS の自動送信（F07）")
        screenshot("10_unsupported")
        compose.onNodeWithTag("manage_2").performClick()
        waitTag("test_mode_switch")
        screenshot("11_settings")
        compose.onNodeWithTag("tab_HOME").performClick()
        waitText("今日（日本時間）の件数")
        screenshot("12_home_after")
    }
}
