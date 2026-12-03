package com.adrianrevilla.trading.app.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

/** ADR-0034: the daily jobs run after the Wall Street close, in this order: ingestion, decision, arena. */
class DailyScheduleTest {
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private static Scheduled scheduled(Class<?> type) throws Exception {
        return type.getMethod("run").getAnnotation(Scheduled.class);
    }

    private static String defaultOf(Scheduled s) {
        String cron = s.cron();
        return cron.substring(cron.indexOf(':') + 1, cron.length() - 1);
    }

    private static ZonedDateTime next(Scheduled s, ZonedDateTime from) {
        return CronExpression.parse(defaultOf(s)).next(from);
    }

    @Test
    void jobsRunInBerlinTimeAfterTheWallStreetCloseAndInOrder() throws Exception {
        Scheduled ingestion = scheduled(DataConfig.ScheduledIngestion.class);
        Scheduled live = scheduled(LiveConfig.ScheduledLiveDay.class);
        Scheduled arena = scheduled(DataConfig.ScheduledArena.class);
        assertThat(ingestion.zone()).isEqualTo("Europe/Berlin");
        assertThat(live.zone()).isEqualTo("Europe/Berlin");
        assertThat(arena.zone()).isEqualTo("Europe/Berlin");

        // a Monday morning in winter: the first run of the day
        ZonedDateTime morning = ZonedDateTime.of(LocalDateTime.of(2026, 12, 7, 6, 0), BERLIN);
        ZonedDateTime ingest = next(ingestion, morning);
        ZonedDateTime decide = next(live, morning);
        ZonedDateTime report = next(arena, morning);
        assertThat(ingest.toLocalTime().toString()).isEqualTo("22:15");
        assertThat(decide.toLocalTime().toString()).isEqualTo("22:30");
        assertThat(report.toLocalTime().toString()).isEqualTo("22:45");
        assertThat(ingest).isBefore(decide);
        assertThat(decide).isBefore(report);
        // the close of Wall Street is 22:00 Berlin (21:00 in the weeks the clocks differ): always before the ingestion
        assertThat(ingest.toLocalTime()).isAfter(java.time.LocalTime.of(22, 0));
    }

    @Test
    void nothingRunsAtTheWeekend() throws Exception {
        ZonedDateTime fridayNight = ZonedDateTime.of(LocalDateTime.of(2026, 12, 4, 23, 0), BERLIN);
        for (Class<?> job : new Class<?>[] {DataConfig.ScheduledIngestion.class, LiveConfig.ScheduledLiveDay.class,
                DataConfig.ScheduledArena.class}) {
            assertThat(next(scheduled(job), fridayNight).getDayOfWeek().toString()).isEqualTo("MONDAY");
        }
    }
}
