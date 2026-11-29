package com.dendentel.app.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 日次集計の境界（Q-036 設計案：日本時間 0 時〜翌 0 時）。
 */
object DayRange {
    val JST: ZoneId = ZoneId.of("Asia/Tokyo")

    /** 指定時刻を含む日の [開始, 終了) をミリ秒で返す。 */
    fun of(epochMillis: Long, zone: ZoneId = JST): Pair<Long, Long> {
        val date = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        return of(date, zone)
    }

    fun of(date: LocalDate, zone: ZoneId = JST): Pair<Long, Long> {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    fun dateOf(epochMillis: Long, zone: ZoneId = JST): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    fun hourOf(epochMillis: Long, zone: ZoneId = JST): Int =
        Instant.ofEpochMilli(epochMillis).atZone(zone).hour
}
