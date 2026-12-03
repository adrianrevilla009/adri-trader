package com.adrianrevilla.trading.adapter.out.marketdata;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.DividendSource;
import com.adrianrevilla.trading.data.domain.Dividend;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/** Cash dividends from Yahoo Finance (ADR-0037): the same unofficial endpoint and rules as the bars, GET only. */
public class YahooDividendSource implements DividendSource {
    private final YahooBarSource yahoo;

    public YahooDividendSource(YahooBarSource yahoo) {
        this.yahoo = Objects.requireNonNull(yahoo, "yahoo");
    }

    @Override
    public String name() {
        return "yahoo-dividends";
    }

    @Override
    public List<Dividend> fetch(Isin isin) throws IOException {
        return yahoo.fetchDividends(isin);
    }
}
