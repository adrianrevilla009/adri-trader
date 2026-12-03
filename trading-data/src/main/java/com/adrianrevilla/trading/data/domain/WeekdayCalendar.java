package com.adrianrevilla.trading.data.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Monday to Friday, with no holidays: the calendar of an exchange whose holidays the bot does not know (ADR-0034).
 * It over-reports "missing trading day" on the exchange's holidays, so a day it lists is only a candidate, never proof of a
 * hole in the data.
 */
public final class WeekdayCalendar implements TradingCalendar {
    @Override
    public boolean isTradingDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY;
    }
}
