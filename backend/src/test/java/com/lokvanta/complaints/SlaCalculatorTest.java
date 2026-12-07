package com.lokvanta.complaints;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SlaCalculatorTest {
    private final SlaCalculator sla = new SlaCalculator();

    @Test
    void fridayEveningRollsToMondayMorning() {
        // Fri 2026-12-04 17:00 IST + 2 business hours = 1h Friday + 1h Monday -> Mon 10:00 IST
        assertEquals(Instant.parse("2026-12-07T04:30:00Z"), sla.addBusinessHours(Instant.parse("2026-12-04T11:30:00Z"), 2));
    }

    @Test
    void weekendStartCountsFromMondayNine() {
        // Sat 2026-12-05 12:00 IST + 1h -> Mon 10:00 IST
        assertEquals(Instant.parse("2026-12-07T04:30:00Z"), sla.addBusinessHours(Instant.parse("2026-12-05T06:30:00Z"), 1));
    }

    @Test
    void businessMinutesBetweenIgnoresBackwardsClock() {
        assertEquals(0L, sla.businessMinutesBetween(Instant.parse("2026-12-05T00:00:00Z"), Instant.parse("2026-12-04T00:00:00Z")));
    }

    @Test
    void pauseOverAWeekendCountsOnlyWorkingTime() {
        // Fri 17:00 IST -> Mon 10:00 IST = 1h Friday + 1h Monday = 120 business minutes (not 65 wall-clock hours)
        assertEquals(120L, sla.businessMinutesBetween(Instant.parse("2026-12-04T11:30:00Z"), Instant.parse("2026-12-07T04:30:00Z")));
    }

    @Test
    void pauseOutsideWorkingHoursCountsNothing() {
        // Sat 10:00 IST -> Sun 20:00 IST
        assertEquals(0L, sla.businessMinutesBetween(Instant.parse("2026-12-05T04:30:00Z"), Instant.parse("2026-12-06T14:30:00Z")));
    }

    @Test
    void extendDueMovesByBusinessTimePaused() {
        // Due Mon 10:00 IST, paused Fri 17:00 -> Mon 10:00 (120 business min): new due = Mon 10:00 + 2h = Mon 12:00 IST
        Instant due = Instant.parse("2026-12-07T04:30:00Z");
        Instant extended = sla.extendDue(due, Instant.parse("2026-12-04T11:30:00Z"), Instant.parse("2026-12-07T04:30:00Z"));
        assertEquals(Instant.parse("2026-12-07T06:30:00Z"), extended);
    }
}
