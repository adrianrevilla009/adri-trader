package com.adrianrevilla.trading.adapter.out.marketdata;

import com.adrianrevilla.trading.data.application.port.out.FxSource;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Daily exchange rates from Yahoo Finance (ADR-0035): the symbol {@code <FROM><TO>=X} (for example {@code EURUSD=X}) quotes
 * how many {@code TO} one {@code FROM} buys, and its daily close is the rate of that day. Same endpoint, chunks and
 * rules as the stock bars: GET only. Yahoo is not an official rate (the ECB is); it is the same source the prices come from
 * and is good enough to price a position, not to file taxes.
 */
public class YahooFxSource implements FxSource {
    private static final Pattern CODE = Pattern.compile("[A-Z]{3}");

    private final YahooBarSource yahoo;

    public YahooFxSource(String baseUrl, int fromYear, LocalDate today) {
        this.yahoo = new YahooBarSource(baseUrl, isin -> Optional.empty(), fromYear, today);
    }

    @Override
    public String name() {
        return "yahoo-fx";
    }

    @Override
    public List<FxRate> fetch(String from, String to) throws IOException {
        if (!CODE.matcher(from).matches() || !CODE.matcher(to).matches() || from.equals(to)) {
            throw new IllegalArgumentException("a currency pair needs two different ISO codes: " + from + "/" + to);
        }
        return yahoo.fetchTicker(from + to + "=X").stream().map(b -> new FxRate(b.date(), b.close())).toList();
    }
}
