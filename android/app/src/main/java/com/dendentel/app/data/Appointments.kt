package com.dendentel.app.data

/** 通話結果が「アポイント」になったとき、その通話のアポイント記録を作る（既にあれば何もしない）。作った（またはあった）記録の ID を返す。 */
suspend fun AppDatabase.ensureAppointment(event: CallEvent, company: String = "", email: String = "", scheduledAt: String = ""): Long {
    appointments().byCall(event.id)?.let { a ->
        // 既にある記録に「次回の約束」だけを入れる（空欄のときのみ・ほかの項目は変えない）
        if (scheduledAt.isNotBlank() && a.scheduledAt.isBlank()) {
            appointments().update(a.copy(scheduledAt = scheduledAt, updatedAt = System.currentTimeMillis()))
        }
        return a.id
    }
    val id = appointments().insert(
        Appointment(
            callEventId = event.id,
            contactId = event.contactId,
            name = event.contactName,
            number = event.number,
            company = company,
            email = email,
            groupName = event.groupName,
            scheduledAt = scheduledAt,
            detail = event.memo,
        )
    )
    return if (id > 0) id else appointments().byCall(event.id)?.id ?: 0
}
