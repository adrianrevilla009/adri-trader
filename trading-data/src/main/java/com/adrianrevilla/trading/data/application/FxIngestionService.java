package com.adrianrevilla.trading.data.application;

import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.application.port.out.FxSource;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/** Downloads and stores the exchange rates of one currency pair. Idempotent: the same rates twice leave the same state. */
public class FxIngestionService {
    private final FxSource source;
    private final FxRateRepository rates;

    public FxIngestionService(FxSource source, FxRateRepository rates) {
        this.source = Objects.requireNonNull(source, "source");
        this.rates = Objects.requireNonNull(rates, "rates");
    }

    /**
     * @return how many daily rates the source gave
     * @throws IOException when the source cannot be read, or gives no rate at all (that is never a good answer)
     */
    public int ingest(String from, String to) throws IOException {
        List<FxRate> fetched = source.fetch(from, to);
        if (fetched.isEmpty()) {
            throw new IOException(source.name() + " gave no " + from + "/" + to + " rates");
        }
        rates.upsert(from, to, fetched);
        return fetched.size();
    }
}
