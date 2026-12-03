package com.adrianrevilla.trading.data.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;

/**
 * NYSE and Nasdaq: weekdays except New Year, Martin Luther King Day (3rd Monday of January), Presidents Day (3rd Monday of
 * February), Good Friday, Memorial Day (last Monday of May), Juneteenth (19 June, since 2022), Independence Day, Labor Day
 * (1st Monday of September), Thanksgiving (4th Thursday of November) and Christmas. A holiday on a Saturday is observed on the
 * Friday before and one on a Sunday on the Monday after; the exception is New Year on a Saturday, which is not observed.
 * Based on the published rules, not verified against the official calendar of every year (unverified); one-off closures
 * (national days of mourning, storms) are not known.
 */
public final class UsCalendar implements TradingCalendar {
    private static final int JUNETEENTH_FROM = 2022;

    @Override
    public boolean isTradingDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return false;
        }
        return !isHoliday(date, date.getYear());
    }

    private static boolean isHoliday(LocalDate date, int year) {
        LocalDate easter = XetraCalendar.easterSunday(year);
        LocalDate newYear = LocalDate.of(year, Month.JANUARY, 1);
        // 1 January on a Saturday is not observed on 31 December
        return (newYear.getDayOfWeek() != DayOfWeek.SATURDAY && date.equals(observed(newYear)))
                || date.equals(nth(year, Month.JANUARY, 3, DayOfWeek.MONDAY))
                || date.equals(nth(year, Month.FEBRUARY, 3, DayOfWeek.MONDAY))
                || date.equals(easter.minusDays(2))
                || date.equals(LocalDate.of(year, Month.MAY, 31).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY)))
                || (year >= JUNETEENTH_FROM && date.equals(observed(LocalDate.of(year, Month.JUNE, 19))))
                || date.equals(observed(LocalDate.of(year, Month.JULY, 4)))
                || date.equals(nth(year, Month.SEPTEMBER, 1, DayOfWeek.MONDAY))
                || date.equals(nth(year, Month.NOVEMBER, 4, DayOfWeek.THURSDAY))
                || date.equals(observed(LocalDate.of(year, Month.DECEMBER, 25)));
    }

    private static LocalDate nth(int year, Month month, int n, DayOfWeek day) {
        return LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, day));
    }

    /** Saturday moves to the Friday before, Sunday to the Monday after. */
    private static LocalDate observed(LocalDate holiday) {
        return switch (holiday.getDayOfWeek()) {
            case SATURDAY -> holiday.minusDays(1);
            case SUNDAY -> holiday.plusDays(1);
            default -> holiday;
        };
    }
}
