package com.lokvanta.complaints;

import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

@Component
public class SlaCalculator {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int WORK_START = 9;
    private static final int WORK_END = 18;

    public Instant addBusinessHours(Instant start, int hours) {
        return addBusinessMinutes(start, hours * 60L);
    }

    /** Moves `start` forward by `minutes` of working time (Mon-Fri, 09:00-18:00 IST). Holidays are not modelled. */
    public Instant addBusinessMinutes(Instant start, long minutes) {
        ZonedDateTime dt = start.atZone(IST);
        long remainingMinutes = minutes;
        while (remainingMinutes > 0) {
            if (isWeekend(dt) || dt.getHour() >= WORK_END) {
                dt = nextWorkStart(dt);
                continue;
            }
            if (dt.getHour() < WORK_START) {
                dt = dt.withHour(WORK_START).withMinute(0).withSecond(0).withNano(0);
            }
            ZonedDateTime dayEnd = dt.withHour(WORK_END).withMinute(0).withSecond(0).withNano(0);
            long minsLeftToday = Duration.between(dt, dayEnd).toMinutes();
            if (remainingMinutes <= minsLeftToday) {
                dt = dt.plusMinutes(remainingMinutes);
                remainingMinutes = 0;
            } else {
                remainingMinutes -= minsLeftToday;
                dt = nextWorkStart(dt);
            }
        }
        return dt.toInstant();
    }

    /** Working minutes elapsed between two instants: the SLA clock only runs in business hours, so a pause is measured the same way. */
    public long businessMinutesBetween(Instant from, Instant to) {
        if (from == null || to == null || !to.isAfter(from)) {
            return 0L;
        }
        ZonedDateTime cur = from.atZone(IST);
        ZonedDateTime end = to.atZone(IST);
        long total = 0;
        while (cur.isBefore(end)) {
            if (isWeekend(cur) || cur.getHour() >= WORK_END) {
                cur = nextWorkStart(cur);
                continue;
            }
            if (cur.getHour() < WORK_START) {
                cur = cur.withHour(WORK_START).withMinute(0).withSecond(0).withNano(0);
            }
            ZonedDateTime dayEnd = cur.withHour(WORK_END).withMinute(0).withSecond(0).withNano(0);
            ZonedDateTime segmentEnd = end.isBefore(dayEnd) ? end : dayEnd;
            if (segmentEnd.isAfter(cur)) {
                total += Duration.between(cur, segmentEnd).toMinutes();
            }
            cur = nextWorkStart(cur);
        }
        return total;
    }

    /** New due date after a pause: the due date moves by the business time the clock was stopped. */
    public Instant extendDue(Instant due, Instant pausedAt, Instant resumedAt) {
        return addBusinessMinutes(due, businessMinutesBetween(pausedAt, resumedAt));
    }

    private boolean isWeekend(ZonedDateTime dt) {
        DayOfWeek dow = dt.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }

    private ZonedDateTime nextWorkStart(ZonedDateTime dt) {
        ZonedDateTime next = dt.plusDays(1).withHour(WORK_START).withMinute(0).withSecond(0).withNano(0);
        while (isWeekend(next)) {
            next = next.plusDays(1);
        }
        return next;
    }
}
