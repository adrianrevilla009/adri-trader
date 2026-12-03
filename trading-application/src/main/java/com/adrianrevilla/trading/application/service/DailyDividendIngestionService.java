package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.IngestMarketData;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.data.application.DividendIngestionService;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Daily download of the dividends of every instrument that is traded for data (ADR-0037). A failure is a warning, not
 * a stop: a dividend that is missed today is read again tomorrow (the source gives the whole history), and no order
 * depends on it.
 */
public class DailyDividendIngestionService implements IngestMarketData {
    private static final Logger LOG = LoggerFactory.getLogger(DailyDividendIngestionService.class);

    private final DividendIngestionService service;
    private final Supplier<List<Instrument>> instruments;
    private final Alerter alerter;

    public DailyDividendIngestionService(DividendIngestionService service, Supplier<List<Instrument>> instruments,
            Alerter alerter) {
        this.service = Objects.requireNonNull(service, "service");
        this.instruments = Objects.requireNonNull(instruments, "instruments");
        this.alerter = Objects.requireNonNull(alerter, "alerter");
    }

    /** @return how many instruments were read without error */
    @Override
    public int run() {
        int ok = 0;
        int fresh = 0;
        for (Instrument i : instruments.get()) {
            try {
                int n = service.ingest(i.isin());
                fresh += n;
                ok++;
                if (n > 0) {
                    LOG.info("Dividends of {}: {} new", i.isin().value(), n);
                }
            } catch (Exception e) {
                LOG.warn("Dividends of {} could not be loaded: {}", i.isin().value(), e.getMessage());
                alerter.alert(Alerter.Level.WARNING, "Dividends of " + i.isin().value() + " could not be loaded: "
                        + e.getMessage());
            }
        }
        if (fresh > 0) {
            alerter.alert(Alerter.Level.INFO, fresh + " new dividend(s) identified");
        }
        return ok;
    }
}
