package com.adrianrevilla.trading.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class JdbcInstrumentStoreTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final Isin NVDA = new Isin("US67066G1040");
    private static final Isin EUNL = new Isin("IE00B4L5Y983");

    private PGSimpleDataSource ds;
    private JdbcInstrumentStore store;

    @BeforeEach
    void setUp() {
        ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(false).load().clean();
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        store = new JdbcInstrumentStore(ds);
    }

    private static Instrument nvda(Long brokerId, boolean active) {
        return new Instrument(NVDA, "US", "USD", AssetType.STOCK, "NVIDIA", "Semiconductors", "NVDA", brokerId, active);
    }

    @Test
    void savesAndReadsBackEveryField() {
        store.save(nvda(1137L, true), "tester");
        store.save(new Instrument(EUNL, "XETRA", "EUR", AssetType.ETF, "MSCI World", "", "", null, false), "tester");

        assertThat(store.find(NVDA)).contains(nvda(1137L, true));
        assertThat(store.findAll()).extracting(Instrument::isin).containsExactly(EUNL, NVDA);
        assertThat(store.find(EUNL).orElseThrow().brokerId()).isNull();
        assertThat(store.find(new Isin("US0378331005"))).isEmpty();
    }

    @Test
    void auditsTheCreationAndEachChangedFieldAndNothingWhenUnchanged() {
        store.save(nvda(null, true), "alice");
        store.save(nvda(null, true), "alice");
        store.save(nvda(1137L, false), "bob");

        assertThat(store.audit(NVDA)).extracting(e -> e.field() + ":" + e.oldValue() + "->" + e.newValue() + "@"
                + e.changedBy()).containsExactly(
                "created:null->STOCK US USD NVIDIA@alice",
                "brokerId:null->1137@bob",
                "active:true->false@bob");
        assertThatThrownBy(() -> new JdbcTemplate(ds).update("DELETE FROM instrument_audit"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> new JdbcTemplate(ds).update("TRUNCATE instrument_audit"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> store.save(nvda(null, true), " ")).hasMessageContaining("changedBy");
    }

    @Test
    void isTheBrokerCatalogueOnlyActiveInstrumentsHaveABrokerIdButAnyIdMapsBack() {
        store.save(nvda(1137L, true), "t");
        assertThat(store.brokerId(NVDA)).contains(1137L);
        assertThat(store.isin(1137L)).contains(NVDA);

        store.save(nvda(1137L, false), "t");
        assertThat(store.brokerId(NVDA)).isEmpty();
        assertThat(store.isin(1137L)).contains(NVDA); // a position opened before still maps to its instrument
        assertThat(store.isin(42L)).isEmpty();
        assertThat(store.brokerId(EUNL)).isEmpty();
    }

    @Test
    void anIsinAndAnEtoroIdAreUnique() {
        store.save(nvda(1137L, true), "t");
        var sameId = new Instrument(EUNL, "XETRA", "EUR", AssetType.ETF, "MSCI World", "", "", 1137L, true);
        assertThatThrownBy(() -> store.save(sameId, "t")).hasMessageContaining("instrument_etoro_id_unique");
        assertThatThrownBy(() -> new JdbcTemplate(ds).update("""
                INSERT INTO instrument (isin, exchange, currency, name) VALUES ('US67066G1040', 'XETRA', 'EUR', 'x')"""))
                .hasMessageContaining("instrument_isin_unique");
    }

    @Test
    void rowsCreatedByTheIngestionBeforeTheCatalogueAreReadable() {
        var bars = new JdbcBarRepository(ds);
        long id = bars.ensureInstrument(EUNL, "XETRA", "EUR", "ACC");
        assertThat(bars.ensureInstrument(EUNL, "OTHER", "EUR", "ACC")).isEqualTo(id); // one listing per ISIN

        Instrument got = store.find(EUNL).orElseThrow();
        assertThat(got.type()).isEqualTo(AssetType.ETF);
        assertThat(got.active()).isTrue();
        assertThat(got.dataTicker()).isEmpty();
        assertThat(got.name()).isEqualTo(EUNL.value());
        assertThat(bars.findInstrumentId(EUNL)).contains(id);
        assertThat(bars.findInstrumentId(NVDA)).isEmpty();
    }
}
