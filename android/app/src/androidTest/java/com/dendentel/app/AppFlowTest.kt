package com.dendentel.app

import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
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
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.WRITE_CONTACTS))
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

    private fun waitText(text: String, substring: Boolean = false, timeout: Long = 30_000) {
        waitOrFail("text=\"$text\"") { compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitTag(tag: String, timeout: Long = 30_000) {
        waitOrFail("tag=$tag") { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * ボタンが**押せる状態になる**まで待つ（2026-12-28・D-066）。
     *
     * [waitTag] は「要素があるか」しか見ない。ところが Compose の `performClick()` は
     * **無効なボタンを押しても黙って何もしない**ので、データが届く前に押すと、
     * その場では何も起きず、ずっと後の待ち合わせで分かりにくく落ちる。
     * 画面のデータは別々の流れで非同期に届くため、押せるようになるまで待つ必要がある。
     */
    private fun waitEnabled(tag: String, timeout: Long = 30_000) {
        waitOrFail("tag=$tag（押せる状態）", timeout) {
            compose.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * 押せるようになるまで待ってから押す。押す直前にも確かめるので、
     * 無効なまま押してしまったときはその行で落ちる（後の待ち合わせで分かりにくく落ちない）。
     */
    private fun clickWhenEnabled(tag: String, scroll: Boolean = false) {
        waitEnabled(tag)
        val node = compose.onNodeWithTag(tag)
        if (scroll) node.performScrollTo()
        node.assertIsEnabled().performClick()
    }

    /** 画面の数字などが変わるのを待つ（押した結果が効いたことを確かめる）。 */
    private fun waitTagText(tag: String, contains: String, timeout: Long = 30_000) {
        waitOrFail("tag=$tag に「$contains」", timeout) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().any { node ->
                node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }
                    ?.joinToString()?.contains(contains) == true
            }
        }
    }

    /** 待ち合わせに失敗したとき、何を待っていたかと画面の状態（スクリーンショット・自動発信の状態）を失敗メッセージに残す。 */
    private fun waitOrFail(what: String, timeout: Long = 30_000, condition: () -> Boolean) {
        try {
            compose.waitUntil(timeout, condition)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            runCatching { screenshot("fail_" + what.filter { it.isLetterOrDigit() }.take(30)) }
            val s = container.autoDial.session.value
            val texts = runCatching {
                compose.onAllNodes(hasText("件", substring = true)).fetchSemanticsNodes().mapNotNull {
                    it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString()
                }.take(8)
            }.getOrDefault(emptyList())
            val db = runBlocking {
                val groups = container.db.groups().observeAll().first()
                val g = groups.firstOrNull { it.name == "テスト顧客" }
                val members = g?.let { container.db.groups().memberIds(it.id) }.orEmpty()
                val contacts = container.contacts.contacts.filter { it.displayName.startsWith("Test") }
                "store=${container.contacts.state.value.javaClass.simpleName} total=${container.contacts.contacts.size} groups=${groups.map { it.name }} members=$members contacts=" +
                    contacts.joinToString { "${it.displayName}#${it.id}:${it.phoneNumbers}" } +
                    " metas=" + contacts.joinToString { "${it.id}=${runBlocking { container.db.contactMeta().get(it.id)?.consent }}" }
            }
            throw AssertionError("待ち合わせ失敗: $what（自動発信: phase=${s?.phase} message=${s?.message}）画面=$texts DB=$db", e)
        }
    }

    /**
     * 相手の詳細で、架電履歴の行（画面の下のほう）までスクロールして text を確かめる。
     * 記録を読み終わる前にスクロールしないよう、見出しの「架電履歴（N 件）」が DB の件数になるまで待つ。
     */
    private fun scrollPersonToResult(name: String, text: String) {
        val n = runBlocking { container.db.calls().observeRecent(300).first().count { it.contactName == name } }
        waitText("架電履歴（$n 件）")
        scrollListTo("person_history", hasText(text))
        waitText(text)
    }

    /**
     * 一覧（LazyColumn）の中の、まだ画面に出ていない項目までスクロールする。
     * 一覧のデータを読み終わる前は項目が見つからないので、見つかるまで少し待ってやり直す（最大 30 秒）。
     */
    private fun scrollListTo(listTag: String, matcher: androidx.compose.ui.test.SemanticsMatcher) {
        waitTag(listTag)
        val deadline = System.currentTimeMillis() + 30_000
        while (true) {
            try {
                compose.onNodeWithTag(listTag).performScrollToNode(matcher)
                return
            } catch (e: AssertionError) {
                if (System.currentTimeMillis() > deadline) {
                    runCatching { screenshot("fail_scroll_" + listTag) }
                    throw AssertionError("一覧 $listTag の中に ${matcher.description} が見つからない", e)
                }
                Thread.sleep(300)
                compose.waitForIdle()
            }
        }
    }

    /** 管理のタブは横にスクロールする並び（7 個・v0.9.16 でバックアップを追加）。画面の外のタブはタップが届かないため、見える位置まで送ってから押す。 */
    private fun clickManageTab(i: Int) {
        compose.onNodeWithTag("manage_$i").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Before
    fun setUp() {
        // テストモード固定・時間帯は終日・間隔最小（CI の時刻に依存させない）
        container.settings.update { it.copy(testMode = true, intervalSec = 5, features = com.dendentel.app.settings.Features()) }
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
        clickManageTab(2)
        compose.onNodeWithTag("template_new").performClick()
        compose.onNodeWithTag("template_name").performTextInput("不在連絡")
        compose.onNodeWithTag("template_body").performTextInput("{会社} {名前}様 先ほどお電話しました。")
        clickWhenEnabled("template_save")
        waitText("不在連絡")
        clickManageTab(1)
        compose.onNodeWithTag("group_name").performTextInput("テスト顧客")
        clickWhenEnabled("group_add")
        waitText("テスト顧客")
        compose.onNodeWithTag("tpl_テスト顧客_不在連絡").performScrollTo().performClick() // グループにテンプレートを設定
        screenshot("02_groups")

        // 3. 電話帳：架空の連絡先が表示される。連絡許可とグループを設定
        compose.onNodeWithTag("tab_CONTACTS").performClick()
        waitText("TestTaro")
        screenshot("03_contacts")
        for (name in listOf("TestTaro", "TestEmergency")) {
            compose.onNodeWithText(name).performClick()
            waitTag("consent_ALLOWED")
            compose.onNodeWithTag("consent_ALLOWED").performScrollTo().performClick()
            compose.onNodeWithTag("member_group_picker").performScrollTo().performClick()
            waitTag("member_group_テスト顧客")
            compose.onNodeWithTag("member_group_テスト顧客").performClick()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) // ドロップダウンを閉じる
            compose.waitForIdle()
            waitText("所属：テスト顧客")
            if (name == "TestTaro") screenshot("04_contact_detail")
            compose.onNodeWithText("← 一覧に戻る").performScrollTo().performClick()
            waitText("TestHanako")
        }

        // 4. 自動発信（テストモード）：緊急番号は除外され、対象は 1 件
        compose.onNodeWithTag("tab_AUTO").performClick()
        waitTag("auto_group_picker")
        compose.onNodeWithTag("auto_group_picker").performClick()
        waitTag("auto_group_テスト顧客（2）")
        compose.onNodeWithTag("auto_group_テスト顧客（2）").performClick()
        waitText("対象 1 件", substring = true)
        waitText("緊急通報番号のため除外")
        compose.onNodeWithTag("sms_on_appointment").performScrollTo().performClick()
        screenshot("05_auto_setup")
        clickWhenEnabled("auto_start", scroll = true)
        waitText("開始する")
        screenshot("06_auto_confirm")
        compose.onNodeWithText("開始する").performClick()
        waitTag("result_APPOINTMENT")
        screenshot("07_auto_result")
        compose.onNodeWithTag("result_APPOINTMENT").performScrollTo().performClick()
        clickWhenEnabled("auto_next", scroll = true) // 対象 1 件なので「結果を記録して終了」
        waitText("リストの最後まで電話しました", substring = true) // v0.9.2 で表示を変更（D-029）
        screenshot("08_auto_finished")

        // 5. 記録の確認：発信は全てテスト（未発信）
        runBlocking {
            val calls = container.db.calls().observeRecent(100).first()
            assertTrue("自動発信の記録がある", calls.isNotEmpty())
            assertTrue("実発信の記録がない", calls.none { it.method == CallMethod.CALL })
            assertEquals("TestTaro", calls.first().contactName)
            val msgs = container.db.messages().observeRecent(100).first()
            assertTrue("実送信の記録がない", msgs.none { it.actualMethod == MessageMethod.SMS })
            assertTrue("アポイントの相手への SMS はテストとして記録", msgs.any { it.actualMethod == MessageMethod.TEST && it.body == "SampleCorp TestTaro様 先ほどお電話しました。" })
        }

        // 6. 履歴・未対応機能の表示
        compose.onNodeWithTag("tab_HISTORY").performClick()
        // v0.9.12 から書き出し・ボックスも一覧と一緒にスクロールする。小さい画面では行が下に隠れるので、行までスクロールしてから確かめる（D-040）
        scrollListTo("history_list", hasTestTag("call_row_TestTaro"))
        waitText("TestTaro", substring = true)
        screenshot("09_history")
        // 人（名前）をタップすると「この人に電話をかける」と架電履歴などのメニューが出る（D-039）。
        // メニューの「この人の架電履歴を見る」で、その人の架電履歴（日時・結果・メモ）が開く
        // v0.9.12 から書き出し・ボックスも一覧と一緒にスクロールするので、行を画面に出してから押す（D-040）
        scrollListTo("history_list", hasTestTag("call_row_TestTaro"))
        compose.onNodeWithTag("call_row_TestTaro").performClick()
        waitTag("call_person_dialog")
        waitText("テスト記録（発信しません）")
        screenshot("09a_call_menu")
        compose.onNodeWithTag("call_person_action_0").performClick()
        waitTag("person_summary")
        // v0.9.12 で相手の詳細（今の状態・タグ・メモ など）が上に増えたので、架電履歴の行は下までスクロールしてから確かめる（D-040）
        scrollPersonToResult("TestTaro", "結果：アポ成立")
        screenshot("09b_person_history")
        compose.onNodeWithTag("person_history").performScrollToIndex(0)
        compose.onNodeWithTag("person_back").performClick()
        waitTag("history_appointments")
        // メニューの「この人に電話をかける」：テストモードなので発信せず、テストの記録が 1 件増えるだけ
        val before = runBlocking { container.db.calls().observeRecent(100).first().size }
        scrollListTo("history_list", hasTestTag("call_row_TestTaro"))
        compose.onNodeWithTag("call_row_TestTaro").performClick()
        waitTag("call_person_call")
        clickWhenEnabled("call_person_call")
        waitText("テストとして記録しました", substring = true)
        waitOrFail("履歴からのテスト記録") { runBlocking { container.db.calls().observeRecent(100).first().size } == before + 1 }
        runBlocking {
            val calls = container.db.calls().observeRecent(100).first()
            assertEquals(CallMethod.TEST, calls.first().method)
            assertEquals("TestTaro", calls.first().contactName)
            assertTrue("実発信の記録がない", calls.none { it.method == CallMethod.CALL })
        }
        screenshot("09c_history_test_call")

        // 番号検索（D-040）：番号の一部で探し、相手の詳細（今の状態のタグ・架電履歴）を開く
        compose.onNodeWithTag("number_search").performTextInput("000-0001")
        waitTag("number_hit_TestTaro")
        screenshot("09d_number_search")
        compose.onNodeWithTag("number_hit_TestTaro").performClick()
        waitTag("person_status_tag")
        compose.onNodeWithTag("person_status_tag").assertTextEquals("アポ成立")
        screenshot("09e_person_detail")
        scrollPersonToResult("TestTaro", "結果：アポ成立")
        compose.onNodeWithTag("person_history").performScrollToIndex(0)
        compose.onNodeWithTag("person_back").performClick()
        waitTag("number_search_results")
        compose.onNodeWithTag("number_search_clear").performClick()
        waitTag("history_callbacks")

        // 再度TEL（D-040）：結果が「再度TEL」の人は、履歴の「再度TEL」に自動で並ぶ。「電話をかける」は確認の画面を出すだけ
        runBlocking {
            val hanako = container.contacts.contacts.first { it.displayName == "TestHanako" }
            container.db.calls().insert(
                com.dendentel.app.data.CallEvent(
                    callId = java.util.UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                    contactId = hanako.id, contactName = hanako.displayName, number = hanako.phoneNumbers.first(),
                    method = CallMethod.TEST, result = com.dendentel.app.data.CallResult.CALLBACK, memo = "夕方にかけ直す",
                )
            )
        }
        // 再度TEL の人数が数え終わる（1 人以上になる）まで待ってから開く
        waitOrFail("再度TEL の人数") {
            compose.onAllNodes(hasText("再度TEL（", substring = true)).fetchSemanticsNodes().any { n ->
                val t = n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString().orEmpty()
                Regex("再度TEL（[1-9]").containsMatchIn(t)
            }
        }
        scrollListTo("history_list", hasTestTag("history_callbacks"))
        compose.onNodeWithTag("history_callbacks").performClick()
        scrollListTo("history_list", hasTestTag("callback_row_TestHanako"))
        waitText("メモ：夕方にかけ直す")
        screenshot("09f_callbacks")
        scrollListTo("history_list", hasTestTag("callback_call_TestHanako"))
        compose.onNodeWithTag("callback_call_TestHanako").performClick()
        waitTag("call_person_dialog")
        waitText("テスト記録（発信しません）")
        compose.onNodeWithTag("call_person_close").performClick()
        runBlocking {
            assertTrue("実発信の記録がない", container.db.calls().observeRecent(100).first().none { it.method == CallMethod.CALL })
        }
        compose.onNodeWithTag("tab_MANAGE").performClick()
        clickManageTab(4)
        waitText("RCS の自動送信（F07）")
        screenshot("10_unsupported")
        clickManageTab(3)
        waitTag("test_mode_switch")
        screenshot("11_settings")
        compose.onNodeWithTag("tab_HOME").performClick()
        waitText("今日（日本時間）の件数")
        screenshot("12_home_after")
    }

    @Test
    fun csvImport_previewRegisterAndUndo() {
        compose.onNodeWithTag("tab_CONTACTS").performClick()
        waitText("TestTaro")
        compose.onNodeWithTag("open_import").performClick()
        waitTag("import_pick")
        screenshot("13_import_screen")

        val context = ApplicationProvider.getApplicationContext<CommunicationApp>()
        val file = java.io.File(context.cacheDir, "import_test.csv")
        // 架空のデータ。2 行目は既存の TestTaro と同じ番号（重複）、4 行目は先頭 0 が消えた番号
        file.writeText(
            "\uFEFF名前,会社,電話番号,グループ\r\n" +
                "ImportJiro,ImportCorp,070-0000-0101,インポート群\r\n" +
                "DupTaro,,090-0000-0001,\r\n" +
                ",,,\r\n" +
                "ImportSaburo,,7000000102,インポート群\r\n",
            Charsets.UTF_8,
        )
        runBlocking {
            container.contacts.refresh()
            val (table, kind) = container.importer.readTable(android.net.Uri.fromFile(file))
            assertTrue(kind.startsWith("CSV"))
            val existing = container.contacts.contacts
            val keys = existing.flatMap { c -> c.phoneNumbers.map { com.dendentel.app.importer.ImportPlanner.numberKey(it) } }.toSet()
            val plan = com.dendentel.app.importer.ImportPlanner.plan(table, keys, existing.map { it.displayName }.toSet())
            assertEquals(2, plan.toImport.size)
            assertEquals(1, plan.count(com.dendentel.app.importer.ImportPlanner.Status.DUPLICATE_EXISTING))
            assertEquals(listOf("07000000102"), plan.rows.last().contact.phones)

            val result = container.importer.import(plan.toImport)
            assertEquals(2, result.created)
            container.contacts.refresh()
            val after = container.contacts.contacts
            val jiro = after.firstOrNull { it.displayName == "ImportJiro" }
            assertTrue("登録された連絡先が電話帳に出る", jiro != null)
            assertEquals("ImportCorp", jiro!!.company)
            assertTrue(after.any { it.displayName == "ImportSaburo" && it.phoneNumbers.contains("07000000102") })
            val group = container.db.groups().observeAll().first().firstOrNull { it.name == "インポート群" }
            assertTrue("グループが作成される", group != null)
            assertEquals(2, container.db.groups().memberIds(group!!.id).size)
            // 連絡許可は設定されない（未確認のまま）
            assertTrue(container.db.contactMeta().get(jiro.id)?.consent != com.dendentel.app.data.Consent.ALLOWED)
        }
        compose.onNodeWithText("← 電話帳に戻る").performClick()
        compose.onNodeWithTag("open_import").performClick()
        waitTag("import_undo")
        screenshot("14_import_history")

        runBlocking {
            val batch = container.db.imports().observeBatches().first().first()
            val undone = container.importer.undo(batch.batchId)
            assertEquals(2, undone.deleted)
            assertEquals(0, undone.remaining)
            container.contacts.refresh()
            assertTrue("取り消しで削除される", container.contacts.contacts.none { it.displayName == "ImportJiro" || it.displayName == "ImportSaburo" })
            assertTrue("既存の連絡先は残る", container.contacts.contacts.any { it.displayName == "TestTaro" })
        }
    }

    @Test
    fun consentReview_allowsSelectedUnknownButKeepsDenied() {
        val ids = runBlocking {
            container.contacts.refresh()
            val all = container.contacts.contacts
            val hanako = all.first { it.displayName == "TestHanako" }.id
            val emergency = all.first { it.displayName == "TestEmergency" }.id
            val before = listOf(hanako, emergency).associateWith { container.db.contactMeta().get(it) }
            container.db.contactMeta().upsert((before[hanako] ?: com.dendentel.app.data.ContactMeta(hanako)).copy(consent = com.dendentel.app.data.Consent.UNKNOWN))
            container.db.contactMeta().upsert((before[emergency] ?: com.dendentel.app.data.ContactMeta(emergency)).copy(consent = com.dendentel.app.data.Consent.DENIED))
            Triple(hanako, emergency, before)
        }
        val (hanako, emergency, before) = ids
        compose.onNodeWithTag("tab_CONTACTS").performClick()
        waitTag("open_consent_review")
        compose.onNodeWithTag("open_consent_review").performClick()
        waitTag("review_list")
        // ここでは絞り込みを使わない（D-066）。
        // 未確認は TestHanako の 1 件だけなので絞り込む必要が無く、入力するとキーボードが出て
        // ボタンに重なり、押したつもりが届かないことがあった。絞り込みは filtersByName で見る。
        // 連絡先と連絡可否は別々の流れで届くので、出そろうまで待つ
        waitTagText("review_count", "未確認 1 件（表示 1 件）")
        scrollListTo("review_list", hasTestTag("review_select_all"))
        clickWhenEnabled("review_select_all")
        // 「すべて選ぶ」が効いたことを確かめてから次へ進む（押せていないまま進むと後で分かりにくく落ちる）
        waitTagText("review_count", "選択 1 件")
        screenshot("15_consent_review")
        scrollListTo("review_list", hasTestTag("review_allow"))
        clickWhenEnabled("review_allow")
        // 確認の画面が出るのを待ってから押す（待たずに押すと、まだ出ていないことがあり CI でたまに落ちていた・2026-12-19）
        waitText("連絡許可にする")
        compose.onNodeWithText("連絡許可にする").performClick()
        waitText("件を連絡許可にしました", substring = true)
        runBlocking {
            assertEquals(com.dendentel.app.data.Consent.ALLOWED, container.db.contactMeta().get(hanako)?.consent)
            assertEquals("拒否はまとめて変更しない", com.dendentel.app.data.Consent.DENIED, container.db.contactMeta().get(emergency)?.consent)
            // 元に戻す
            before.forEach { (id, m) -> container.db.contactMeta().upsert(m ?: com.dendentel.app.data.ContactMeta(id)) }
        }
    }

    /**
     * 連絡先の確認画面の絞り込み（D-066 で分けた）。
     * **ボタンを押さない**ので、キーボードがボタンに重なる問題の影響を受けない。
     */
    @Test
    fun consentReview_filtersByName() {
        val hanako = runBlocking {
            container.contacts.refresh()
            val id = container.contacts.contacts.first { it.displayName == "TestHanako" }.id
            val before = container.db.contactMeta().get(id)
            container.db.contactMeta().upsert((before ?: com.dendentel.app.data.ContactMeta(id)).copy(consent = com.dendentel.app.data.Consent.UNKNOWN))
            id to before
        }
        compose.onNodeWithTag("tab_CONTACTS").performClick()
        waitTag("open_consent_review")
        compose.onNodeWithTag("open_consent_review").performClick()
        waitTag("review_list")
        waitTagText("review_count", "表示 1 件")

        compose.onNodeWithTag("review_search").performTextInput("TestHanako")
        waitTagText("review_count", "表示 1 件")

        compose.onNodeWithTag("review_search").performTextClearance()
        compose.onNodeWithTag("review_search").performTextInput("該当なしの名前")
        waitTagText("review_count", "表示 0 件")
        waitText("条件に合う連絡先がありません", substring = true)

        runBlocking {
            val (id, before) = hanako
            container.db.contactMeta().upsert(before ?: com.dendentel.app.data.ContactMeta(id))
        }
    }

    /** メッセージタブ（D-027）：送り方・テンプレート・送信ボタン・送信予約の欄が出る（テストモード・送信はしない）。 */
    @Test
    fun messagesTab_showsMethodsAndScheduleSection() {
        compose.onNodeWithTag("tab_MESSAGES").performClick()
        waitTag("method_SMS")
        compose.onNodeWithTag("sms_send_now").assertExists()
        compose.onNodeWithTag("sms_schedule").assertExists()
        compose.onNodeWithTag("method_MMS").performClick()
        waitTag("mms_pick_image")
        compose.onNodeWithTag("mms_open").assertExists()
        waitText("送信予約", substring = true)
        screenshot("30_messages")
    }

    @Test
    fun featureSwitch_turnsOffSmsAndShowsUnusedPermissions() {
        compose.onNodeWithTag("tab_MANAGE").performClick()
        clickManageTab(3)
        waitTag("feature_sms")
        compose.onNodeWithTag("feature_sms").performScrollTo().performClick()
        compose.waitUntil(10_000) { !container.settings.current.features.sms }
        compose.onNodeWithTag("show_unused_permissions").performScrollTo().performClick()
        waitText("PROCESS_OUTGOING_CALLS", substring = true)
        screenshot("16_permissions")
        runBlocking {
            val r = container.messages.send(null, "架空", "09000000001", "テスト本文", null, testMode = true, dailyLimit = 30)
            assertTrue("SMS オフなら送信もテスト記録もしない", r is com.dendentel.app.messaging.MessageService.Outcome.Refused)
        }
        container.settings.updateFeatures { it.copy(sms = true) }
    }

    /** 管理 → バックアップ（v0.9.16）：保存・戻すのボタンと、パスワードなしの注意が出る（ファイルの選択画面は開かない）。 */
    @Test
    fun backupTab_showsSaveRestoreAndWarning() {
        compose.onNodeWithTag("tab_MANAGE").performClick()
        clickManageTab(6)
        waitTag("backup_save")
        compose.onNodeWithTag("backup_warning").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("backup_pick").performScrollTo().assertIsDisplayed()
        waitText("パスワードを付けません", substring = true)
        screenshot("40_backup")
    }
}
