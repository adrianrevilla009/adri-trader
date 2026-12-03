package com.adrianrevilla.trading.app.config;

import com.adrianrevilla.trading.adapter.out.persistence.JdbcInstrumentStore;
import com.adrianrevilla.trading.application.port.out.AgentStore;
import com.adrianrevilla.trading.application.service.InstrumentService;
import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

/**
 * Wiring only (ADR-0025, ADR-0034): the instrument catalogue, its use cases and its seed. The seed runs once the
 * database is migrated and before anything reads the catalogue (ingestion, agents, broker): first the instruments of
 * the environment ({@code TRADING_INGESTION_*}, {@code TRADING_ETORO_INSTRUMENTS}, the way the universe was configured
 * before the catalogue), then the recommended universe. Both only add what is missing.
 */
@Configuration
public class CatalogConfig {
    private static final Logger LOG = LoggerFactory.getLogger(CatalogConfig.class);
    static final String RECOMMENDED = "catalog/recommended.csv";

    @Bean
    JdbcInstrumentStore instrumentStore(DataSource dataSource) {
        return new JdbcInstrumentStore(dataSource);
    }

    @Bean
    @DependsOn("flywayInitializer")
    InstrumentService instrumentService(JdbcInstrumentStore store, AgentStore agents, IngestionProperties ingestion,
            EtoroProperties etoro, CatalogProperties catalog) {
        var service = new InstrumentService(store, agents);
        int fromEnv = service.seed(fromEnvironment(ingestion, etoro), "seed:environment");
        int recommended = catalog.seedRecommended() ? service.seed(recommended(), "seed:recommended") : 0;
        if (fromEnv + recommended > 0) {
            LOG.info("Instrument catalogue seeded: {} from the environment, {} from the recommended universe", fromEnv,
                    recommended);
        }
        return service;
    }

    /** Instruments named by the old variables: EUR ETFs on Xetra, the only universe there was before ADR-0034. */
    static List<Instrument> fromEnvironment(IngestionProperties ingestion, EtoroProperties etoro) {
        Map<Isin, String> tickers = new HashMap<>();
        ingestion.yahooTickers().stream().filter(e -> !e.isBlank()).forEach(e -> {
            String[] kv = e.split("=", 2);
            if (kv.length != 2) {
                throw new IllegalArgumentException("trading.ingestion.yahoo-tickers entry must be ISIN=ticker: " + e);
            }
            tickers.put(new Isin(kv[0].trim()), kv[1].trim());
        });
        Map<Isin, Long> ids = etoro.instrumentIds();
        Set<Isin> all = new LinkedHashSet<>();
        ingestion.isins().forEach(i -> all.add(new Isin(i)));
        all.addAll(ids.keySet());
        List<Instrument> out = new ArrayList<>();
        for (Isin isin : all) {
            String ticker = tickers.getOrDefault(isin, "");
            out.add(new Instrument(isin, "XETRA", "EUR", AssetType.ETF, ticker.isEmpty() ? isin.value() : ticker, "",
                    ticker, ids.get(isin), true));
        }
        return out;
    }

    /** The recommended universe shipped with the bot ({@value #RECOMMENDED}); a malformed line stops the start. */
    static List<Instrument> recommended() {
        try (InputStream in = CatalogConfig.class.getClassLoader().getResourceAsStream(RECOMMENDED)) {
            if (in == null) {
                throw new IllegalStateException(RECOMMENDED + " is missing from the classpath");
            }
            return parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Lines {@code isin;exchange;currency;type;name;sector;ticker;eToro id}; blank lines and # comments are skipped. */
    static List<Instrument> parse(List<String> lines) {
        List<Instrument> out = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split(";", -1);
            if (f.length != 8) {
                throw new IllegalArgumentException("catalogue line needs 8 fields separated by ';': " + line);
            }
            Long id = f[7].isBlank() ? null : Long.parseLong(f[7].trim());
            out.add(new Instrument(new Isin(f[0].trim()), f[1].trim(), f[2].trim(), AssetType.valueOf(f[3].trim()),
                    f[4], f[5], f[6].trim(), id, true));
        }
        return out;
    }
}
