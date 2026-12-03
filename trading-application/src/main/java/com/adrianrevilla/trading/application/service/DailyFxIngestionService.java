package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.IngestMarketData;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.data.application.FxIngestionService;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Daily download of the exchange rates the bot needs (ADR-0035): one pair for each currency of the catalogue that is not
 * the base currency. Idempotent, retries with growing wait and alerts when a pair cannot be loaded: without its rates the
 * instruments in that currency have no usable prices.
 */
public class DailyFxIngestionService implements IngestMarketData {
    private static final Logger LOG = LoggerFactory.getLogger(DailyFxIngestionService.class);
    private static final int MAX_ATTEMPTS = 3;

    private final FxIngestionService service;
    private final String baseCurrency;
    private final Supplier<Set<String>> currencies;
    private final Alerter alerter;
    private final long baseBackoffMillis;

    /** @param currencies read on every run: the currencies the catalogue needs (the base one may be in it) */
    public DailyFxIngestionService(FxIngestionService service, String baseCurrency, Supplier<Set<String>> currencies,
            Alerter alerter, long baseBackoffMillis) {
        this.service = Objects.requireNonNull(service, "service");
        this.baseCurrency = Objects.requireNonNull(baseCurrency, "baseCurrency");
        this.currencies = Objects.requireNonNull(currencies, "currencies");
        this.alerter = Objects.requireNonNull(alerter, "alerter");
        this.baseBackoffMillis = baseBackoffMillis;
    }

    /** @return how many pairs were loaded */
    @Override
    public int run() {
        int ok = 0;
        int needed = 0;
        for (String currency : currencies.get().stream().sorted().toList()) {
            if (currency.equals(baseCurrency)) {
                continue;
            }
            needed++;
            try {
                int n = withRetry(currency);
                LOG.info("Exchange rates {}/{}: {} days", currency, baseCurrency, n);
                ok++;
            } catch (Exception e) {
                LOG.error("Exchange rates {}/{} failed", currency, baseCurrency, e);
                alerter.alert(Alerter.Level.CRITICAL, "Exchange rates " + currency + "/" + baseCurrency
                        + " could not be loaded: " + e.getMessage());
            }
        }
        if (needed > 0) {
            alerter.alert(Alerter.Level.INFO, "Exchange rates loaded: " + ok + "/" + needed + " pairs");
        }
        return ok;
    }

    private int withRetry(String currency) throws Exception {
        Exception last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return service.ingest(currency, baseCurrency);
            } catch (Exception e) {
                last = e;
                LOG.warn("Attempt {}/{} for {}/{} failed: {}", attempt, MAX_ATTEMPTS, currency, baseCurrency,
                        e.getMessage());
                if (attempt < MAX_ATTEMPTS) {
                    Thread.sleep(baseBackoffMillis * (1L << (attempt - 1)));
                }
            }
        }
        throw last;
    }
}
