package com.adrianrevilla.trading.app.config;

import com.adrianrevilla.trading.adapter.out.marketdata.CsvDirectoryBarSource;
import com.adrianrevilla.trading.adapter.out.marketdata.EcbFxSource;
import com.adrianrevilla.trading.adapter.out.marketdata.YahooBarSource;
import com.adrianrevilla.trading.adapter.out.marketdata.YahooDividendSource;
import com.adrianrevilla.trading.adapter.out.marketdata.YahooFxSource;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcArenaJournal;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcBarRepository;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcDividendLedger;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcEcbRateRepository;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcFxRateRepository;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcInstrumentStore;
import com.adrianrevilla.trading.application.port.in.AccrueDividends;
import com.adrianrevilla.trading.application.port.in.IngestMarketData;
import com.adrianrevilla.trading.application.port.in.RunArenaDay;
import com.adrianrevilla.trading.application.port.out.ArenaJournal;
import com.adrianrevilla.trading.application.service.ArenaDayService;
import com.adrianrevilla.trading.application.service.ConvertingBarRepository;
import com.adrianrevilla.trading.application.service.DailyDividendIngestionService;
import com.adrianrevilla.trading.application.service.DailyEcbRatesService;
import com.adrianrevilla.trading.application.service.DailyFxIngestionService;
import com.adrianrevilla.trading.application.service.DailyIngestionService;
import com.adrianrevilla.trading.application.service.DividendAccrualService;
import com.adrianrevilla.trading.application.service.InstrumentService;
import com.adrianrevilla.trading.arena.adapter.out.report.FileArenaReportPublisher;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.CapitalPolicy;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.DividendIngestionService;
import com.adrianrevilla.trading.data.application.FxIngestionService;
import com.adrianrevilla.trading.data.application.IngestionService;
import com.adrianrevilla.trading.data.application.port.out.BarRepository;
import com.adrianrevilla.trading.data.application.port.out.BarSource;
import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import java.nio.file.Path;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
public class DataConfig {

    @Bean
    FxRateRepository fxRateRepository(DataSource dataSource) {
        return new JdbcFxRateRepository(dataSource);
    }

    /** Prices are stored in the currency of each instrument and come out in the base currency (ADR-0035). */
    @Bean
    BarRepository barRepository(DataSource dataSource, FxRateRepository fxRates, CurrencyProperties currency) {
        return new ConvertingBarRepository(new JdbcBarRepository(dataSource), fxRates, currency.base());
    }

    @Bean
    IngestionService ingestionService(BarRepository repository) {
        // each instrument is validated with the calendar of its own exchange (ADR-0034)
        return IngestionService.perExchange(repository);
    }

    /** Disabled by default: needs a configured data directory and universe. */
    @Bean
    @ConditionalOnProperty(name = "trading.ingestion.enabled", havingValue = "true")
    ScheduledIngestion scheduledIngestion(IngestionService service, Alerter alerter, IngestionProperties props,
            java.time.Clock clock, JdbcInstrumentStore catalogue, InstrumentService instruments,
            FxRateRepository fxRates, CurrencyProperties currency, DataSource dataSource, EcbProperties ecb) {
        BarSource source;
        if (props.source().equals("yahoo")) {
            // the Yahoo symbol of each ISIN comes from the catalogue (ADR-0034), read on every fetch
            source = new YahooBarSource(props.yahooBaseUrl(),
                    isin -> catalogue.find(isin).map(Instrument::dataTicker), props.fromYear(),
                    java.time.LocalDate.now(clock));
        } else {
            source = new CsvDirectoryBarSource("csv", Path.of(props.csvDir()));
        }
        // every active catalogue entry with a data ticker, read on every run (instruments is only here to seed first)
        java.util.Objects.requireNonNull(instruments, "instruments");
        IngestMarketData bars = new DailyIngestionService(service, source,
                () -> catalogue.findAll().stream().filter(Instrument::active).filter(Instrument::hasDataTicker).toList(),
                alerter, 2000, clock, 30);
        IngestMarketData job = bars;
        if (props.source().equals("yahoo")) {
            // the exchange rates first: the prices of an instrument in another currency are useless without them
            IngestMarketData fx = new DailyFxIngestionService(
                    new FxIngestionService(new YahooFxSource(props.yahooBaseUrl(), props.fromYear(),
                            java.time.LocalDate.now(clock)), fxRates),
                    currency.base(),
                    () -> catalogue.findAll().stream().filter(Instrument::active).filter(Instrument::hasDataTicker)
                            .map(Instrument::currency).collect(java.util.stream.Collectors.toSet()),
                    alerter, 2000);
            // dividends last: they need the instruments (created with their bars) and the fills already in the ledger (ADR-0037)
            JdbcDividendLedger dividendLedger = new JdbcDividendLedger(dataSource);
            YahooBarSource dividendFeed = new YahooBarSource(props.yahooBaseUrl(),
                    isin -> catalogue.find(isin).map(Instrument::dataTicker),
                    java.time.LocalDate.now(clock).getYear() - 1, java.time.LocalDate.now(clock));
            IngestMarketData dividends = new DailyDividendIngestionService(
                    new DividendIngestionService(new YahooDividendSource(dividendFeed), dividendLedger),
                    () -> catalogue.findAll().stream().filter(Instrument::active).filter(Instrument::hasDataTicker).toList(),
                    alerter);
            AccrueDividends accrual = new DividendAccrualService(dividendLedger, dividendLedger, dividendLedger, alerter,
                    clock, 45);
            // official rates for the tax ledger only (ADR-0039): the base currency and those of the catalogue
            IngestMarketData ecbRates = new DailyEcbRatesService(
                    new FxIngestionService(new EcbFxSource(ecb.baseUrl(), props.fromYear()),
                            new JdbcEcbRateRepository(dataSource)),
                    () -> {
                        var all = catalogue.findAll().stream().filter(Instrument::active).map(Instrument::currency)
                                .collect(java.util.stream.Collectors.toCollection(java.util.HashSet::new));
                        all.add(currency.base());
                        return all;
                    }, alerter);
            job = () -> {
                fx.run();
                ecbRates.run();
                int n = bars.run();
                dividends.run();
                accrual.run();
                return n;
            };
        }
        return new ScheduledIngestion(job, props.runOnStartup());
    }

    @Bean
    ArenaJournal arenaJournal(DataSource dataSource) {
        return new JdbcArenaJournal(dataSource);
    }

    /** Disabled by default: needs the universe and the benchmark. Runs after the ingestion. */
    @Bean
    @ConditionalOnProperty(name = "trading.arena.enabled", havingValue = "true")
    ScheduledArena scheduledArena(BarRepository repository, ArenaJournal journal, Alerter alerter,
            ArenaProperties props, CapitalPolicy capitalPolicy, JdbcInstrumentStore catalogue,
            InstrumentService instruments, CostsProperties costs, CurrencyProperties currency) {
        java.util.Objects.requireNonNull(instruments, "instruments"); // the catalogue is seeded before the arena reads it
        // the arena plays the active catalogue instruments that have data (ADR-0034)
        List<Isin> universe = catalogue.findAll().stream().filter(Instrument::active).filter(Instrument::hasDataTicker)
                .map(Instrument::isin).toList();
        RunArenaDay job = new ArenaDayService(repository, universe,
                new Isin(props.benchmark()), props.capitalOrMinimum(capitalPolicy), journal, alerter,
                new FileArenaReportPublisher(Path.of(props.reportDir())), props.start(),
                costs.toModel(catalogue.findAll().stream().filter(Instrument::active).filter(Instrument::hasDataTicker)
                        .filter(i -> !i.currency().equals(currency.base())).map(Instrument::isin)
                        .collect(java.util.stream.Collectors.toSet())));
        return new ScheduledArena(job);
    }

    public static class ScheduledArena {
        private final RunArenaDay job;

        ScheduledArena(RunArenaDay job) {
            this.job = job;
        }

        // nosemgrep: java-scheduled-without-lock -- exactly one instance runs by design (ADR-0009/0026) and the day is claimed atomically in the database (trading_day), so a distributed lock adds nothing
        @Scheduled(cron = "${trading.arena.cron:0 45 22 * * MON-FRI}", zone = "Europe/Berlin")
        public void run() {
            job.run();
        }
    }

    public static class ScheduledIngestion {
        private final IngestMarketData job;
        private final boolean runOnStartup;

        ScheduledIngestion(IngestMarketData job, boolean runOnStartup) {
            this.job = job;
            this.runOnStartup = runOnStartup;
        }

        /** One-off backfill: set trading.ingestion.run-on-startup=true for the first run. */
        @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
        @org.springframework.core.annotation.Order(1)   // before the live day, which needs today's data
        public void onReady() {
            if (runOnStartup) {
                job.run();
            }
        }

        /** After the Wall Street close (22:00 Berlin; 21:00 in the weeks when only one side changes the clock), Monday to Friday. */
        // nosemgrep: java-scheduled-without-lock -- exactly one instance runs by design (ADR-0009/0026) and the day is claimed atomically in the database (trading_day), so a distributed lock adds nothing
        @Scheduled(cron = "${trading.ingestion.cron:0 15 22 * * MON-FRI}", zone = "Europe/Berlin")
        public void run() {
            job.run();
        }
    }
}
