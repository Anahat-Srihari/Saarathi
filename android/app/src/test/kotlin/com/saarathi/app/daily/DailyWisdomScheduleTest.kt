package com.saarathi.app.daily

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class DailyWisdomScheduleTest {
    @Test fun laterTodayWhenTheHourIsStillAhead() {
        assertEquals(30L, DailyWisdom.minutesUntil(8, 0, LocalDateTime.of(2026, 12, 2, 7, 30)))
    }

    @Test fun tomorrowWhenTheHourHasPassed() {
        // 23:47 -> 08:00 next day is 8 h 13 min, never 16 h like the old periodic job
        assertEquals(8L * 60 + 13, DailyWisdom.minutesUntil(8, 0, LocalDateTime.of(2026, 12, 1, 23, 47)))
    }

    @Test fun exactlyOnTheHourMeansTomorrow() {
        assertEquals(24L * 60, DailyWisdom.minutesUntil(8, 0, LocalDateTime.of(2026, 12, 2, 8, 0)))
    }
}
