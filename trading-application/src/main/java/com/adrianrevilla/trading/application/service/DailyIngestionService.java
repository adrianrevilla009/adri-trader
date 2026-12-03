package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.IngestMarketData;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.IngestionService;
import com.adrianrevilla.trading.data.application.port.out.BarSource;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Daily ingestion of every active instrument of the catalogue that has a data ticker (ADR-0034), each on its own
 * exchange. Idempotent (upsert), retries with growing wait and alerts when
 * something does not add up. Runs on a single thread (ADR-0012).
 */
public class DailyIngestionService implements IngestMarketData {
    private static final Logger LOG = LoggerFactory.getLogger(DailyIngestionService.class);
    private static final int MAX_ATTEMPTS = 3;

    private final IngestionService service;
    private final BarSource source;
    private final Supplier<List<Instrument>> universe;
    private final Alerter alerter;
    private final long baseBackoffMillis;
    private final java.time.Clock clock;
    private final Integer recentDays;

    public DailyIngestionService(IngestionService service, BarSource source, List<Isin> universe, String exchange,
            Alerter alerter, long baseBackoffMillis) {
        this(service, source, universe, exchange, alerter, baseBackoffMillis, java.time.Clock.systemUTC(), null);
    }

    /**
     * @param recentDays when set, only critical issues dated within that many days alert as CRITICAL; older ones stay in
     *     the database and in the INFO summary, so a known historic hole does not alert every night
     */
    public DailyIngestionService(IngestionService service, BarSource source, List<Isin> universe, String exchange,
            Alerter alerter, long baseBackoffMillis, java.time.Clock clock, Integer recentDays) {
        this(service, source, fixed(universe, exchange), alerter, baseBackoffMillis, clock, recentDays);
    }

    /** @param universe read on every run: the instruments to ingest (the catalogue can change while the bot runs) */
    public DailyIngestionService(IngestionService service, BarSource source, Supplier<List<Instrument>> universe,
            Alerter alerter, long baseBackoffMillis, java.time.Clock clock, Integer recentDays) {
        this.clock = clock;
        this.recentDays = recentDays;
        this.service = service;
        this.source = source;
        this.universe = java.util.Objects.requireNonNull(universe, "universe");
        this.alerter = alerter;
        this.baseBackoffMillis = baseBackoffMillis;
    }

    /** @return number of instruments ingested without critical issues */
    @Override
    public int run() {
        int ok = 0;
        List<Instrument> instruments = universe.get();
        for (Instrument instrument : instruments) {
            Isin isin = instrument.isin();
            try {
                var report = withRetry(instrument);
                var critical = report.issues().stream()
                        .filter(i -> i.severity() == com.adrianrevilla.trading.data.domain.QualityIssue.Severity.CRITICAL).toList();
                long recent = critical.stream().filter(this::isRecent).count();
                if (recent > 0) {
                    alerter.alert(Alerter.Level.CRITICAL, "Critical data issues for " + isin.value() + ": " + recent);
                } else {
                    ok++;
                    if (!critical.isEmpty()) {
                        LOG.info("{}: {} historic critical issues stored, none recent", isin.value(), critical.size());
                    }
                }
            } catch (Exception e) {
                LOG.error("Ingestion failed for {}", isin.value(), e);
                alerter.alert(Alerter.Level.CRITICAL, "Ingestion failed for " + isin.value() + ": " + e.getMessage());
            }
        }
        alerter.alert(Alerter.Level.INFO, "Ingestion finished: " + ok + "/" + instruments.size() + " clean");
        return ok;
    }

    private boolean isRecent(com.adrianrevilla.trading.data.domain.QualityIssue i) {
        return recentDays == null || !i.date().isBefore(java.time.LocalDate.now(clock).minusDays(recentDays));
    }

    private static Supplier<List<Instrument>> fixed(List<Isin> isins, String exchange) {
        // the old way (a fixed list on one exchange): EUR ETFs, as the v1 universe was (ADR-0001)
        List<Instrument> list = isins.stream()
                .map(i -> new Instrument(i, exchange, "EUR", AssetType.ETF, i.value(), "", "", null, true)).toList();
        return () -> list;
    }

    private IngestionService.Report withRetry(Instrument instrument) throws Exception {
        Isin isin = instrument.isin();
        Exception last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return service.ingest(isin, instrument.exchange(), source.name(), source.fetch(isin), List.of(source.name()));
            } catch (Exception e) {
                last = e;
                LOG.warn("Attempt {}/{} failed for {}: {}", attempt, MAX_ATTEMPTS, isin.value(), e.getMessage());
                if (attempt < MAX_ATTEMPTS) {
                    Thread.sleep(baseBackoffMillis * (1L << (attempt - 1)));
                }
            }
        }
        throw last;
    }
}
