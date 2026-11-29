package com.dendentel.app.data.repo

import com.dendentel.app.data.dao.CallEventDao
import com.dendentel.app.data.entity.CallEvent
import kotlinx.coroutines.flow.Flow
import java.util.Calendar

/** 日次発着信統計（F17）。JST 0時境界で当日の発信/着信件数を集計。 */
class StatsRepository(private val callEventDao: CallEventDao) {

    fun observeHistory(): Flow<List<CallEvent>> = callEventDao.observeAll()

    suspend fun totalCallCount(): Int = callEventDao.count()

    data class DailyCounts(val outgoing: Int, val incoming: Int)

    /** 本日(端末ローカル時刻の0時〜翌0時)の発信/着信件数。 */
    suspend fun todayCounts(now: Long = System.currentTimeMillis()): DailyCounts {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val from = cal.timeInMillis
        val to = from + 24L * 60 * 60 * 1000
        val out = callEventDao.countBetween("OUT", from, to)
        val inc = callEventDao.countBetween("IN", from, to)
        return DailyCounts(out, inc)
    }

    suspend fun addEvent(event: CallEvent): Long = callEventDao.insert(event)
}
