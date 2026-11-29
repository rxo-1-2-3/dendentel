package com.dendentel.app.core.error

import com.dendentel.app.core.log.AppLog

/**
 * エラー管理（G1項目23）。docs/error_catalog.md のコード体系に対応する独自エラー型。
 * ※コードは独自設計であり Android 公式エラー番号ではない。
 */
sealed class AppError(val code: String, val userMessage: String, val cause: Throwable? = null) {
    class Database(detail: String, cause: Throwable? = null) :
        AppError("DB_001", "データの保存・読み込みに失敗しました。$detail", cause)

    class Migration(detail: String, cause: Throwable? = null) :
        AppError("DB_002", "データ構造の更新に失敗しました。$detail", cause)

    class CsvIo(detail: String, cause: Throwable? = null) :
        AppError("CSV_001", "CSV の入出力に失敗しました。$detail", cause)

    class CsvFormat(detail: String, cause: Throwable? = null) :
        AppError("CSV_002", "CSV の内容に問題があります。$detail", cause)

    class PermissionDenied(detail: String) :
        AppError("PERM_001", "権限が許可されていないため、この機能は利用できません。$detail")

    /** 未検証・未実装機能が呼ばれた場合（実装済みに見せない安全弁）。 */
    class Unsupported(feature: String) :
        AppError("SEC_001", "$feature は現在ご利用いただけません（技術検証待ち）。")

    fun report(): AppError {
        AppLog.w("AppError[$code] $userMessage")
        cause?.let { AppLog.e("cause of $code", it) }
        return this
    }
}

/** 未実装機能の明示。実装済みとして扱わないための例外。 */
class FeatureNotAvailableException(feature: String) :
    UnsupportedOperationException("$feature は未実装/技術検証待ちです")
