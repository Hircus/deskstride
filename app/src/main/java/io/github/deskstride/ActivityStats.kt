package io.github.deskstride

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

data class Totals(val distanceM: Int, val steps: Int, val durationS: Long, val count: Int)

/** Aggregates and calendar math for the Activities screen (pure, unit-tested). */
object ActivityStats {
    fun totals(list: List<Session>) =
        Totals(list.sumOf { it.distanceM }, list.sumOf { it.steps }, list.sumOf { it.durationS }, list.size)

    fun date(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** Sessions that started between [from] and [to], both days included. */
    fun between(all: List<Session>, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        all.filter { date(it.startMs, zone) in from..to }

    fun weekStart(day: LocalDate, locale: Locale): LocalDate =
        day.with(TemporalAdjusters.previousOrSame(WeekFields.of(locale).firstDayOfWeek))

    /** Month grid cells: leading nulls so day 1 falls under its weekday column (weeks start per [locale]). */
    fun monthCells(month: YearMonth, locale: Locale): List<LocalDate?> {
        val first = month.atDay(1)
        val lead = (first.dayOfWeek.value - WeekFields.of(locale).firstDayOfWeek.value + 7) % 7
        return List<LocalDate?>(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    }
}
