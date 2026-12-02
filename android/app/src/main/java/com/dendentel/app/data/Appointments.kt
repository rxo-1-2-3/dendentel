package com.dendentel.app.data

/** 通話結果が「アポイント」になったとき、その通話のアポイント記録を作る（既にあれば何もしない）。作った（またはあった）記録の ID を返す。 */
suspend fun AppDatabase.ensureAppointment(event: CallEvent, company: String = "", email: String = ""): Long {
    appointments().byCall(event.id)?.let { return it.id }
    val id = appointments().insert(
        Appointment(
            callEventId = event.id,
            contactId = event.contactId,
            name = event.contactName,
            number = event.number,
            company = company,
            email = email,
            groupName = event.groupName,
            detail = event.memo,
        )
    )
    return if (id > 0) id else appointments().byCall(event.id)?.id ?: 0
}
