package com.dendentel.app.feature

import com.dendentel.app.core.error.FeatureNotAvailableException

/**
 * 将来機能の分離境界（システム設計・Part5）。
 * 未検証機能はここで「インターフェース＋利用不可スタブ」として分離し、
 * 実際には動作させない（実装済みに見せない）。検証・契約が済むまで差し替えない。
 */

enum class FeatureState { UNSUPPORTED, NOT_VERIFIED, DISABLED, AVAILABLE }

/** 発信（F04/F05）。G1 では未実装（実発信しない）。 */
interface CallGateway {
    val state: FeatureState
    suspend fun placeCall(number: String): Nothing
}

object NoopCallGateway : CallGateway {
    override val state = FeatureState.NOT_VERIFIED
    override suspend fun placeCall(number: String): Nothing =
        throw FeatureNotAvailableException("自動/手動発信(F04/F05)")
}

/** メッセージ送信（F06/F07）。SMS は hard restricted・RCS は公開API無し（C-1/C-13）。 */
interface MessageGateway {
    val state: FeatureState
    suspend fun send(number: String, body: String): Nothing
}

object NoopMessageGateway : MessageGateway {
    override val state = FeatureState.NOT_VERIFIED
    override suspend fun send(number: String, body: String): Nothing =
        throw FeatureNotAvailableException("SMS/RCS送信(F06/F07)")
}

/** VoIP（F14）。正規事業者契約が前提。 */
interface VoipGateway {
    val state: FeatureState
}

object UnsupportedVoipGateway : VoipGateway {
    override val state = FeatureState.UNSUPPORTED
}

/** 複数端末同期（F16）。初期はローカルのみ（AP-08）。 */
interface SyncGateway {
    val state: FeatureState
}

object UnsupportedSyncGateway : SyncGateway {
    override val state = FeatureState.NOT_VERIFIED
}

/** 端末OS推定（F12）。本質的に低精度・断定しない（C-7）。 */
interface DeviceInference {
    val state: FeatureState
    fun estimate(contactId: Long): String // 常に "不明"
}

object UnknownDeviceInference : DeviceInference {
    override val state = FeatureState.NOT_VERIFIED
    override fun estimate(contactId: Long): String = "不明"
}

/** 外部API / AI専用MCP（F19/F20）。初期ローカル・承認必須。 */
interface ExternalGateway {
    val state: FeatureState
}

object UnsupportedExternalGateway : ExternalGateway {
    override val state = FeatureState.NOT_VERIFIED
}

/** 分離した将来機能の一覧（UI 表示用）。利用不可であることを明示する。 */
data class FutureFeature(val id: String, val title: String, val state: FeatureState, val note: String)

object FeatureRegistry {
    val futureFeatures = listOf(
        FutureFeature("F04/F05", "発着信・自動発信", FeatureState.NOT_VERIFIED, "技術検証待ち。G1では発信しません"),
        FutureFeature("F06", "SMS送信", FeatureState.NOT_VERIFIED, "hard restricted / ROLE_SMS 経路を検証後"),
        FutureFeature("F07", "RCS送信", FeatureState.UNSUPPORTED, "一般配布アプリの公開APIなし（SMS代替）"),
        FutureFeature("F12", "端末OS推定", FeatureState.NOT_VERIFIED, "低精度・断定しない"),
        FutureFeature("F14", "VoIP(既存番号通知)", FeatureState.UNSUPPORTED, "正規事業者契約が前提"),
        FutureFeature("F15", "複数端末通話", FeatureState.UNSUPPORTED, "事業者/API依存"),
        FutureFeature("F16", "複数端末同期", FeatureState.NOT_VERIFIED, "初期はローカルのみ"),
        FutureFeature("F19/F20", "外部API・MCP", FeatureState.NOT_VERIFIED, "承認必須・段階構築"),
    )
}
