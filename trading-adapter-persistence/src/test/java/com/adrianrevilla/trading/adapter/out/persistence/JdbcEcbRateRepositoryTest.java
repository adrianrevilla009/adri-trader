package com.adrianrevilla.trading.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.data.domain.FxRate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class JdbcEcbRateRepositoryTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private JdbcEcbRateRepository repo;

    @BeforeEach
    void setUp() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(false).load().clean();
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        repo = new JdbcEcbRateRepository(ds);
    }

    @Test
    void aPublishedRateIsNeverOverwritten() {
        var day = LocalDate.parse("2026-06-05");
        repo.upsert("EUR", "USD", List.of(new FxRate(day, new BigDecimal("1.1702"))));
        repo.upsert("EUR", "USD", List.of(new FxRate(day, new BigDecimal("9.9999")),
                new FxRate(day.plusDays(3), new BigDecimal("1.1800"))));

        assertThat(repo.series("EUR", "USD")).extracting(r -> r.rate().stripTrailingZeros().toPlainString())
                .containsExactly("1.1702", "1.18");
    }

    @Test
    void onlyRatesPerEuroAreStored() {
        assertThatThrownBy(() -> repo.upsert("USD", "EUR", List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repo.series("USD", "DKK")).isInstanceOf(IllegalArgumentException.class);
    }
}
