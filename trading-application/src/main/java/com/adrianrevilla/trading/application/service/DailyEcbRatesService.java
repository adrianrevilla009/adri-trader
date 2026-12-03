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
 * Daily download of the official ECB rates of every currency the bot uses except the euro (ADR-0039). They are for the tax
 * ledger only. A failure is a warning, not a stop: the source gives the whole history, so the next day fills the gap, and
 * the tax ledger refuses to convert a trade that has no rate.
 */
public class DailyEcbRatesService implements IngestMarketData {
    private static final Logger LOG = LoggerFactory.getLogger(DailyEcbRatesService.class);

    private final FxIngestionService service;
    private final Supplier<Set<String>> currencies;
    private final Alerter alerter;

    public DailyEcbRatesService(FxIngestionService service, Supplier<Set<String>> currencies, Alerter alerter) {
        this.service = Objects.requireNonNull(service, "service");
        this.currencies = Objects.requireNonNull(currencies, "currencies");
        this.alerter = Objects.requireNonNull(alerter, "alerter");
    }

    /** @return how many currencies were loaded */
    @Override
    public int run() {
        int ok = 0;
        for (String currency : currencies.get().stream().filter(c -> !c.equals("EUR")).sorted().toList()) {
            try {
                int n = service.ingest("EUR", currency);
                LOG.info("ECB rates EUR/{}: {} days", currency, n);
                ok++;
            } catch (Exception e) {
                LOG.warn("ECB rates EUR/{} could not be loaded: {}", currency, e.getMessage());
                alerter.alert(Alerter.Level.WARNING, "Official ECB rates for " + currency + " could not be loaded: "
                        + e.getMessage());
            }
        }
        return ok;
    }
}
