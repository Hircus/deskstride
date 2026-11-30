package io.github.deskstride

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale

class ActivityStatsTest {
    @Test fun weekStartsOnLocaleFirstDay() {
        val sun = LocalDate.of(2026, 11, 29)
        assertEquals(LocalDate.of(2026, 11, 23), ActivityStats.weekStart(sun, Locale.ITALY))
        assertEquals(sun, ActivityStats.weekStart(sun, Locale.US))
    }

    @Test fun monthGridAlignsFirstDay() {
        // 1 Nov 2026 is a Sunday: last column with Monday-first weeks, first with Sunday-first
        val it = ActivityStats.monthCells(YearMonth.of(2026, 11), Locale.ITALY)
        assertEquals(6, it.takeWhile { d -> d == null }.size)
        assertEquals(36, it.size)
        assertEquals(0, ActivityStats.monthCells(YearMonth.of(2026, 11), Locale.US).takeWhile { d -> d == null }.size)
    }

    @Test fun betweenIncludesBothEnds() {
        fun at(d: Int, h: Int) = LocalDate.of(2026, 11, d).atTime(h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun s(start: Long) = Session(start, start + 600_000, 500, 20, 700, emptyList())
        val all = listOf(s(at(22, 23)), s(at(23, 0)), s(at(29, 23)), s(at(30, 0)))
        val week = ActivityStats.between(all, LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 29), ZoneOffset.UTC)
        assertEquals(2, week.size)
        assertEquals(Totals(1000, 1400, 1200, 2), ActivityStats.totals(week))
    }
}
