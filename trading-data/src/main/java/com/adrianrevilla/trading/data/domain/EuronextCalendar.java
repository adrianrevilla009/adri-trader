package com.adrianrevilla.trading.data.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;

/**
 * Euronext (Paris, Amsterdam, Brussels, Lisbon): weekdays except New Year, Good Friday, Easter Monday, 1 May, 25 and
 * 26 December. 24 and 31 December are trading days (with an early close). Based on the published holiday pattern, not
 * verified against the official calendar of every year (unverified).
 */
public final class EuronextCalendar implements TradingCalendar {
    @Override
    public boolean isTradingDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return false;
        }
        int day = date.getDayOfMonth();
        Month month = date.getMonth();
        if ((month == Month.JANUARY && day == 1) || (month == Month.MAY && day == 1)
                || (month == Month.DECEMBER && (day == 25 || day == 26))) {
            return false;
        }
        LocalDate easter = XetraCalendar.easterSunday(date.getYear());
        return !date.equals(easter.minusDays(2)) && !date.equals(easter.plusDays(1));
    }
}
