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
        ZonedDateTime dt = start.atZone(IST);
        int remainingMinutes = hours * 60;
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
                remainingMinutes -= (int) minsLeftToday;
                dt = nextWorkStart(dt);
            }
        }
        return dt.toInstant();
    }

    public long pausedMillis(Instant pausedAt, Instant resumedAt) {
        if (pausedAt == null || resumedAt == null || !resumedAt.isAfter(pausedAt)) {
            return 0L;
        }
        return Duration.between(pausedAt, resumedAt).toMillis();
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
