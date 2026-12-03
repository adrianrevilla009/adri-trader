package com.adrianrevilla.trading.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class JdbcFxRateRepositoryTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private PGSimpleDataSource ds;
    private JdbcFxRateRepository repo;

    @BeforeEach
    void setUp() {
        ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(false).load().clean();
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        repo = new JdbcFxRateRepository(ds);
    }

    private static FxRate rate(String date, String r) {
        return new FxRate(LocalDate.parse(date), new BigDecimal(r));
    }

    @Test
    void storesASeriesPerPairInDateOrderAndReloadingReplacesTheDay() {
        repo.upsert("EUR", "USD", List.of(rate("2025-01-03", "1.0300"), rate("2025-01-02", "1.0250")));
        repo.upsert("DKK", "USD", List.of(rate("2025-01-02", "0.1400")));
        repo.upsert("EUR", "USD", List.of(rate("2025-01-03", "1.0310"), rate("2025-01-06", "1.0400")));

        assertThat(repo.series("EUR", "USD")).extracting(r -> r.date() + "=" + r.rate().stripTrailingZeros()
                .toPlainString()).containsExactly("2025-01-02=1.025", "2025-01-03=1.031", "2025-01-06=1.04");
        assertThat(repo.series("DKK", "USD")).hasSize(1);
        assertThat(repo.series("USD", "EUR")).isEmpty(); // a pair has one direction
    }

    @Test
    void refusesAPairWithItself() {
        assertThatThrownBy(() -> repo.upsert("USD", "USD", List.of(rate("2025-01-02", "1"))))
                .hasMessageContaining("fx_rate");
    }

    @Test
    void theBarRepositoryKnowsTheCurrencyOfAnInstrument() {
        var bars = new JdbcBarRepository(ds);
        long id = bars.ensureInstrument(new Isin("IE00B4L5Y983"), "XETRA", "EUR", "ACC");
        assertThat(bars.instrumentCurrency(id)).isEqualTo("EUR");
        assertThatThrownBy(() -> bars.instrumentCurrency(id + 1000)).hasMessageContaining("no instrument");
        new JdbcTemplate(ds).update("UPDATE instrument SET currency = 'USD' WHERE id = ?", id);
        assertThat(bars.instrumentCurrency(id)).isEqualTo("USD");
    }
}
