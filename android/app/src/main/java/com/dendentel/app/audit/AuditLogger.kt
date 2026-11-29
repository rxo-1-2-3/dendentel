package com.dendentel.app.audit

import com.dendentel.app.data.AuditDao
import com.dendentel.app.data.AuditEvent

/** 端末内の監査ログ（承認・開始・停止などの操作記録）。電話番号は記録しない。 */
class AuditLogger(private val dao: AuditDao) {
    suspend fun log(action: String, detail: String = "") {
        runCatching { dao.insert(AuditEvent(action = action, detail = detail)) }
    }
}
