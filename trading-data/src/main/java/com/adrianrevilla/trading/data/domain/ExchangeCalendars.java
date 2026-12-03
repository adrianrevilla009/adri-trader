package com.adrianrevilla.trading.data.domain;

import java.util.Locale;
import java.util.Map;

/**
 * The calendar of each exchange of the catalogue (ADR-0034), by the exchange code used there. An exchange whose holidays
 * are not known gets {@link WeekdayCalendar}: the data check still runs, but see {@link #known(String)}.
 */
public final class ExchangeCalendars {
    private static final Map<String, TradingCalendar> KNOWN = Map.of(
            "XETRA", new XetraCalendar(),
            "US", new UsCalendar(),
            "EURONEXT", new EuronextCalendar());
    private static final TradingCalendar UNKNOWN = new WeekdayCalendar();

    private ExchangeCalendars() {
    }

    /** The calendar of the exchange; weekdays only when its holidays are not known. */
    public static TradingCalendar forExchange(String exchange) {
        return KNOWN.getOrDefault(normalise(exchange), UNKNOWN);
    }

    /** True when the exchange has its own holiday calendar; false means its holidays are guessed as none. */
    public static boolean known(String exchange) {
        return KNOWN.containsKey(normalise(exchange));
    }

    private static String normalise(String exchange) {
        return exchange == null ? "" : exchange.strip().toUpperCase(Locale.ROOT);
    }
}
