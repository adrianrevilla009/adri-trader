package com.adrianrevilla.trading.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.application.port.out.DividendAccrualStore.Accrual;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.domain.Dividend;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class JdbcDividendLedgerTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final Isin ISIN = new Isin("IE00B4L5Y983");

    private JdbcTemplate jdbc;
    private JdbcDividendLedger ledger;

    @BeforeEach
    void setUp() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(false).load().clean();
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        ledger = new JdbcDividendLedger(ds);
        jdbc.update("INSERT INTO instrument(isin, exchange, currency, distribution) VALUES (?, 'XETRA', 'EUR', 'DIST')",
                ISIN.value());
    }

    private void fill(String agent, String side, String qty, String at) {
        UUID order = UUID.randomUUID();
        Long instrument = jdbc.queryForObject("SELECT id FROM instrument WHERE isin = ?", Long.class, ISIN.value());
        jdbc.update("INSERT INTO trade_order(id, agent_id, instrument_id, side, amount_eur, state) VALUES (?,?,?,?,10,'FILLED')",
                order, agent, instrument, side);
        jdbc.update("INSERT INTO fill(id, order_id, quantity, price, filled_at) VALUES (?,?,?,10,?::timestamptz)",
                UUID.randomUUID(), order, new BigDecimal(qty), at);
    }

    @Test
    void storesEventsOnceAndReadsThemByWindow() {
        var d = new Dividend(LocalDate.parse("2026-06-10"), new BigDecimal("0.35"));
        assertThat(ledger.saveNew(ISIN, List.of(d))).isEqualTo(1);
        assertThat(ledger.saveNew(ISIN, List.of(d))).isZero();

        assertThat(ledger.findBetween(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-30")))
                .singleElement().satisfies(s -> {
                    assertThat(s.isin()).isEqualTo(ISIN);
                    assertThat(s.currency()).isEqualTo("EUR");
                    assertThat(s.amountPerShare()).isEqualByComparingTo("0.35");
                });
        assertThat(ledger.findBetween(LocalDate.parse("2026-07-01"), LocalDate.parse("2026-07-30"))).isEmpty();
    }

    @Test
    void unknownInstrumentWaitsForItsBars() {
        assertThatThrownBy(() -> ledger.saveNew(new Isin("US0378331005"), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unitsHeldBeforeTheExDateAreNetOfSalesAndIgnoreLaterFills() {
        fill("a1", "BUY", "5", "2026-06-01T10:00:00Z");
        fill("a1", "SELL", "2", "2026-06-05T10:00:00Z");
        fill("a2", "BUY", "3", "2026-06-12T10:00:00Z");
        fill("a3", "BUY", "1", "2026-06-02T10:00:00Z");
        fill("a3", "SELL", "1", "2026-06-03T10:00:00Z");

        var held = ledger.unitsHeldBefore(ISIN, LocalDate.parse("2026-06-10"));

        assertThat(held).containsOnlyKeys("a1");
        assertThat(held.get("a1")).isEqualByComparingTo("3");
    }

    @Test
    void accrualsAreIdempotentAndAppendOnly() {
        var a = new Accrual("a1", ISIN, LocalDate.parse("2026-06-10"), new BigDecimal("3"), new BigDecimal("0.35"),
                new BigDecimal("1.05"), "EUR");
        assertThat(ledger.saveIfAbsent(a)).isTrue();
        assertThat(ledger.saveIfAbsent(a)).isFalse();

        assertThat(ledger.findAll()).singleElement().satisfies(r -> {
            assertThat(r.agentId()).isEqualTo("a1");
            assertThat(r.grossAmount()).isEqualByComparingTo("1.05");
        });
        assertThatThrownBy(() -> jdbc.update("UPDATE dividend_accrual SET gross_amount = 9")).isNotNull();
        assertThatThrownBy(() -> jdbc.update("DELETE FROM dividend_accrual")).isNotNull();
    }
}
