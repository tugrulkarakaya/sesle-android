package app.sesle

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToLong

/** Sunday 19:00 to Sunday 19:00, in local civil time even across daylight saving changes. */
internal data class Week(val end: LocalDate, val words: Long, val seconds: Long) {
    fun due(zone: ZoneId) = end.atTime(19, 0).atZone(zone).toInstant().toEpochMilli()
    fun change(weeks: List<Week>): Long? {
        val prior = weeks.find { it.end == end.minusWeeks(1) }?.words ?: return null
        return if (prior > 0) ((words - prior) * 100.0 / prior).roundToLong() else null
    }

    fun encode() = JSONObject().put("end", end.toString()).put("words", words).put("seconds", seconds)

    companion object {
        fun ending(now: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate {
            val here = Instant.ofEpochMilli(now).atZone(zone)
            val sunday = here.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            return if (here.dayOfWeek == DayOfWeek.SUNDAY && here.hour >= 19) sunday.plusWeeks(1) else sunday
        }

        fun decode(array: JSONArray?) = List(array?.length() ?: 0) { i ->
            val obj = requireNotNull(array).getJSONObject(i)
            Week(LocalDate.parse(obj.getString("end")), obj.getLong("words"), obj.getLong("seconds"))
        }

        fun add(weeks: List<Week>, end: LocalDate, words: Long, seconds: Long): List<Week> {
            val old = weeks.find { it.end == end }
            // Keep a third window so a slightly delayed alarm can still compare completed weeks.
            return listOf(Week(end, (old?.words ?: 0) + words, (old?.seconds ?: 0) + seconds)) +
                weeks.filter { it.end < end && it.end >= end.minusWeeks(2) }
        }
    }
}
