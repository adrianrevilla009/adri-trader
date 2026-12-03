package com.adrianrevilla.trading.data.application;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.DividendRepository;
import com.adrianrevilla.trading.data.application.port.out.DividendSource;
import com.adrianrevilla.trading.data.domain.Dividend;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/** Downloads and stores the dividends of one instrument (ADR-0037). Idempotent. */
public class DividendIngestionService {
    private final DividendSource source;
    private final DividendRepository dividends;

    public DividendIngestionService(DividendSource source, DividendRepository dividends) {
        this.source = Objects.requireNonNull(source, "source");
        this.dividends = Objects.requireNonNull(dividends, "dividends");
    }

    /**
     * @return how many dividends were new. Zero is a normal answer: most ETFs that accumulate and many shares pay none.
     * @throws IOException when the source cannot be read
     */
    public int ingest(Isin isin) throws IOException {
        List<Dividend> fetched = source.fetch(isin);
        return fetched.isEmpty() ? 0 : dividends.saveNew(isin, fetched);
    }
}
