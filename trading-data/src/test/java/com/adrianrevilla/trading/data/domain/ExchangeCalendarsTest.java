package com.adrianrevilla.trading.data.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExchangeCalendarsTest {
    private static LocalDate d(String s) {
        return LocalDate.parse(s);
    }

    private static List<LocalDate> closedWeekdays(TradingCalendar c, int year) {
        return d(year + "-01-01").datesUntil(d((year + 1) + "-01-01"))
                .filter(x -> x.getDayOfWeek().getValue() < 6 && !c.isTradingDay(x)).toList();
    }

    @Test
    void usHolidaysOf2024() {
        assertThat(closedWeekdays(new UsCalendar(), 2024)).containsExactly(d("2024-01-01"), d("2024-01-15"),
                d("2024-02-19"), d("2024-03-29"), d("2024-05-27"), d("2024-06-19"), d("2024-07-04"), d("2024-09-02"),
                d("2024-11-28"), d("2024-12-25"));
    }

    @Test
    void usHolidaysOf2025AndTheObservedRule() {
        // Saturday 4 July 2026 is observed on Friday 3 July; 2025 has no weekend holiday except none moved
        assertThat(closedWeekdays(new UsCalendar(), 2025)).containsExactly(d("2025-01-01"), d("2025-01-20"),
                d("2025-02-17"), d("2025-04-18"), d("2025-05-26"), d("2025-06-19"), d("2025-07-04"), d("2025-09-01"),
                d("2025-11-27"), d("2025-12-25"));
        assertThat(closedWeekdays(new UsCalendar(), 2026)).containsExactly(d("2026-01-01"), d("2026-01-19"),
                d("2026-02-16"), d("2026-04-03"), d("2026-05-25"), d("2026-06-19"), d("2026-07-03"), d("2026-09-07"),
                d("2026-11-26"), d("2026-12-25"));
        // Sunday 1 January 2023 is observed on Monday 2 January; Saturday 1 January 2022 is not observed at all
        assertThat(new UsCalendar().isTradingDay(d("2023-01-02"))).isFalse();
        assertThat(new UsCalendar().isTradingDay(d("2021-12-31"))).isTrue();
        // Juneteenth became a market holiday in 2022
        assertThat(new UsCalendar().isTradingDay(d("2021-06-18"))).isTrue();
        assertThat(new UsCalendar().isTradingDay(d("2022-06-20"))).isFalse(); // Sunday 19 June observed on Monday
    }

    @Test
    void euronextTradesOn24And31DecemberButXetraDoesNot() {
        assertThat(new EuronextCalendar().isTradingDay(d("2025-12-24"))).isTrue();
        assertThat(new EuronextCalendar().isTradingDay(d("2025-12-31"))).isTrue();
        assertThat(new XetraCalendar().isTradingDay(d("2025-12-24"))).isFalse();
        assertThat(closedWeekdays(new EuronextCalendar(), 2025)).containsExactly(d("2025-01-01"), d("2025-04-18"),
                d("2025-04-21"), d("2025-05-01"), d("2025-12-25"), d("2025-12-26"));
        assertThat(new EuronextCalendar().isTradingDay(d("2025-04-19"))).isFalse(); // Saturday
    }

    @Test
    void anUnknownExchangeIsWeekdaysOnlyAndSaysSo() {
        assertThat(ExchangeCalendars.known("XETRA")).isTrue();
        assertThat(ExchangeCalendars.known(" us ")).isTrue();
        assertThat(ExchangeCalendars.known("EURONEXT")).isTrue();
        assertThat(ExchangeCalendars.known("COPENHAGEN")).isFalse();
        assertThat(ExchangeCalendars.known(null)).isFalse();
        assertThat(ExchangeCalendars.forExchange("XETRA")).isInstanceOf(XetraCalendar.class);
        assertThat(ExchangeCalendars.forExchange("us")).isInstanceOf(UsCalendar.class);
        assertThat(ExchangeCalendars.forExchange("EURONEXT")).isInstanceOf(EuronextCalendar.class);
        TradingCalendar other = ExchangeCalendars.forExchange("COPENHAGEN");
        assertThat(other).isInstanceOf(WeekdayCalendar.class);
        assertThat(other.isTradingDay(d("2025-12-25"))).isTrue();
        assertThat(other.isTradingDay(d("2025-12-27"))).isFalse(); // Saturday
        assertThat(other.isTradingDay(d("2025-12-28"))).isFalse(); // Sunday
        assertThat(ExchangeCalendars.forExchange(null)).isInstanceOf(WeekdayCalendar.class);
    }
}
