package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.application.port.in.ManageInstruments.AddInstrument;
import com.adrianrevilla.trading.application.port.in.ManageInstruments.InstrumentAlreadyExistsException;
import com.adrianrevilla.trading.application.port.in.ManageInstruments.InstrumentInUseException;
import com.adrianrevilla.trading.application.port.in.ManageInstruments.InstrumentNotFoundException;
import com.adrianrevilla.trading.application.port.in.ManageInstruments.UpdateInstrument;
import com.adrianrevilla.trading.application.read.InstrumentView;
import com.adrianrevilla.trading.core.domain.AgentConfig;
import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.CapitalPolicy;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.core.domain.TradingMode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InstrumentServiceTest {
    private static final String NVDA = "US67066G1040";
    private static final String SAP = "DE0007164600";

    private InMemoryInstrumentStore store;
    private InMemoryAgentStore agents;
    private InstrumentService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryInstrumentStore();
        agents = new InMemoryAgentStore();
        service = new InstrumentService(store, agents);
    }

    private static AddInstrument nvda(Long brokerId, Boolean active) {
        return new AddInstrument(NVDA, "us", " usd ", "stock", "NVIDIA", "Semiconductors", "NVDA", brokerId, active);
    }

    @Test
    void addsAnInstrumentNormalisingCodesAndActiveByDefault() {
        InstrumentView v = service.add(nvda(1137L, null), "alice");

        assertThat(v).isEqualTo(new InstrumentView(NVDA, "US", "USD", "STOCK", "NVIDIA", "Semiconductors", "NVDA",
                1137L, true, true));
        assertThat(service.catalogue()).containsExactly(v);
        assertThat(service.findInstrument(NVDA)).contains(v);
        assertThat(service.instrumentAudit(NVDA)).singleElement()
                .satisfies(a -> assertThat(a.actor()).isEqualTo("alice"));
        assertThat(service.add(new AddInstrument(" de0007164600 ", "XETRA", "EUR", "ETF", "SAP", null, null, null,
                false), "a").active()).isFalse();
        assertThat(service.tradable()).containsExactly(new Isin(NVDA));
    }

    @Test
    void anInstrumentWithoutBrokerIdFeedsDataButIsNotTradable() {
        InstrumentView v = service.add(nvda(null, true), "a");
        assertThat(v.tradable()).isFalse();
        assertThat(service.tradable()).isEmpty();
    }

    @Test
    void anEtoroIdAlreadyInUseIsAConflictNotADatabaseError() {
        service.add(nvda(1137L, true), "a");

        assertThatThrownBy(() -> service.add(new AddInstrument(SAP, "XETRA", "EUR", "STOCK", "SAP", "", "SAP.DE", 1137L,
                true), "a")).isInstanceOf(InstrumentInUseException.class).hasMessageContaining("1137");
        service.add(new AddInstrument(SAP, "XETRA", "EUR", "STOCK", "SAP", "", "SAP.DE", null, true), "a");
        assertThatThrownBy(() -> service.update(SAP, new UpdateInstrument(null, null, null, 1137L, null, null), "a"))
                .isInstanceOf(InstrumentInUseException.class);
        // the instrument that owns the id can be updated with its own id
        service.update(NVDA, new UpdateInstrument("NVIDIA Corp", null, null, 1137L, null, null), "a");
    }

    @Test
    void seedLeavesOutAnEtoroIdThatBelongsToAnotherInstrument() {
        service.add(nvda(1137L, true), "a");

        service.seed(List.of(new Instrument(new Isin(SAP), "XETRA", "EUR", AssetType.STOCK, "SAP", "", "SAP.DE", 1137L,
                true)), "seed");

        assertThat(service.findInstrument(SAP)).get().satisfies(v -> assertThat(v.brokerId()).isNull());
    }

    @Test
    void rejectsADuplicateAndBadInputWithoutStoringAnything() {
        service.add(nvda(null, true), "a");
        assertThatThrownBy(() -> service.add(nvda(null, true), "a"))
                .isInstanceOf(InstrumentAlreadyExistsException.class).hasMessageContaining(NVDA);
        assertThatThrownBy(() -> service.add(new AddInstrument(null, "US", "USD", "STOCK", "n", "", "", null, true),
                "a")).hasMessageContaining("isin is required");
        assertThatThrownBy(() -> service.add(new AddInstrument(SAP, " ", "EUR", "STOCK", "n", "", "", null, true),
                "a")).hasMessageContaining("exchange is required");
        assertThatThrownBy(() -> service.add(new AddInstrument(SAP, null, "EUR", "STOCK", "n", "", "", null, true),
                "a")).hasMessageContaining("exchange is required");
        assertThatThrownBy(() -> service.add(new AddInstrument(SAP, "XETRA", null, "STOCK", "n", "", "", null, true),
                "a")).hasMessageContaining("currency is required");
        assertThatThrownBy(() -> service.add(new AddInstrument(SAP, "XETRA", "EUR", null, "n", "", "", null, true),
                "a")).hasMessageContaining("type is required");
        assertThatThrownBy(() -> service.add(new AddInstrument(SAP, "XETRA", "EUR", "BOND", "n", "", "", null, true),
                "a")).hasMessageContaining("type must be ETF or STOCK, was BOND");
        assertThatThrownBy(() -> service.add(nvda(null, true), " ")).hasMessageContaining("actor");
        assertThatThrownBy(() -> service.add(nvda(null, true), null)).hasMessageContaining("actor");
        assertThatThrownBy(() -> service.add(null, "a")).isInstanceOf(NullPointerException.class);
        assertThat(store.findAll()).hasSize(1);
    }

    @Test
    void updatesOnlyTheGivenFieldsAndKeepsWhatDefinesTheInstrument() {
        service.add(nvda(null, true), "a");

        InstrumentView v = service.update(NVDA, new UpdateInstrument("NVIDIA Corp", null, null, 1137L, null, null), "b");
        assertThat(v).isEqualTo(new InstrumentView(NVDA, "US", "USD", "STOCK", "NVIDIA Corp", "Semiconductors",
                "NVDA", 1137L, true, true));

        v = service.update(NVDA, new UpdateInstrument(null, "AI", "NVDA.X", null, null, false), "b");
        assertThat(v).isEqualTo(new InstrumentView(NVDA, "US", "USD", "STOCK", "NVIDIA Corp", "AI", "NVDA.X",
                1137L, false, false));

        v = service.update(NVDA, new UpdateInstrument(null, null, null, null, true, true), "b");
        assertThat(v.brokerId()).isNull();
        assertThat(v.active()).isTrue();
        v = service.update(NVDA, new UpdateInstrument(null, null, null, null, false, null), "b");
        assertThat(v.brokerId()).isNull();
        assertThat(service.instrumentAudit(NVDA)).hasSize(4);
    }

    @Test
    void anUpdateNeedsAKnownInstrumentAndConsistentInput() {
        service.add(nvda(1137L, true), "a");
        var noop = new UpdateInstrument(null, null, null, null, null, null);
        assertThatThrownBy(() -> service.update(SAP, noop, "a")).isInstanceOf(InstrumentNotFoundException.class);
        assertThatThrownBy(() -> service.update("not-an-isin", noop, "a"))
                .isInstanceOf(InstrumentNotFoundException.class);
        assertThatThrownBy(() -> service.update(null, noop, "a")).isInstanceOf(InstrumentNotFoundException.class);
        assertThatThrownBy(() -> service.update(NVDA, new UpdateInstrument(null, null, null, 5L, true, null), "a"))
                .hasMessageContaining("either brokerId or clearBrokerId");
        assertThatThrownBy(() -> service.update(NVDA, noop, " ")).hasMessageContaining("actor");
        assertThatThrownBy(() -> service.update(NVDA, null, "a")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> service.update(NVDA, new UpdateInstrument(" ", null, null, null, null, null), "a"))
                .hasMessageContaining("name is required");
        assertThat(service.findInstrument(NVDA).orElseThrow().brokerId()).isEqualTo(1137L);
        assertThat(service.findInstrument(SAP)).isEmpty();
        assertThat(service.findInstrument("bad")).isEmpty();
        assertThat(service.findInstrument(null)).isEmpty();
        assertThatThrownBy(() -> service.instrumentAudit(SAP)).isInstanceOf(InstrumentNotFoundException.class);
    }

    @Test
    void anInstrumentUsedByAnAgentCannotStopBeingTradable() {
        service.add(nvda(1137L, true), "a");
        service.add(new AddInstrument(SAP, "XETRA", "EUR", "STOCK", "SAP", "", "SAP.DE", 2000L, true), "a");
        agents.save(AgentConfig.create("t1", "trend", Map.of(), List.of(new Isin(NVDA)), new BigDecimal("40"),
                List.of(), TradingMode.DEMO, new CapitalPolicy(BigDecimal.TEN, new BigDecimal("0.25"))), "a");

        assertThatThrownBy(() -> service.update(NVDA, new UpdateInstrument(null, null, null, null, null, false), "a"))
                .isInstanceOf(InstrumentInUseException.class).hasMessageContaining("t1");
        assertThatThrownBy(() -> service.update(NVDA, new UpdateInstrument(null, null, null, null, true, null), "a"))
                .isInstanceOf(InstrumentInUseException.class);
        // still tradable after the change: fine
        assertThat(service.update(NVDA, new UpdateInstrument("NVIDIA Corp", null, null, 1138L, null, null), "a")
                .brokerId()).isEqualTo(1138L);
        // nobody uses SAP
        assertThat(service.update(SAP, new UpdateInstrument(null, null, null, null, null, false), "a").tradable())
                .isFalse();
        assertThat(service.findInstrument(NVDA).orElseThrow().tradable()).isTrue();
    }

    @Test
    void theSeedAddsWhatIsMissingAndOnlyFillsEmptyValues() {
        Instrument seeded = new Instrument(new Isin(NVDA), "US", "USD", AssetType.STOCK, "NVIDIA", "Chips", "NVDA",
                1137L, true);
        service.add(new AddInstrument(NVDA, "US", "USD", "STOCK", "Mine", "", "", null, false), "a");
        service.add(new AddInstrument(SAP, "XETRA", "EUR", "STOCK", "SAP", "Software", "SAP.DE", 9L, true), "a");
        Instrument other = new Instrument(new Isin("US0378331005"), "US", "USD", AssetType.STOCK, "Apple", "", "AAPL",
                null, true);
        Instrument sapSeed = new Instrument(new Isin(SAP), "XETRA", "EUR", AssetType.STOCK, "S", "X", "S.DE", 1L,
                true);

        assertThat(service.seed(List.of(seeded, other, sapSeed), "seed")).isEqualTo(2);

        assertThat(store.find(new Isin(NVDA)).orElseThrow()).isEqualTo(new Instrument(new Isin(NVDA), "US", "USD",
                AssetType.STOCK, "Mine", "Chips", "NVDA", 1137L, false));
        assertThat(store.find(other.isin())).contains(other);
        assertThat(service.findInstrument(SAP).orElseThrow().brokerId()).isEqualTo(9L);
        int saves = store.saves();
        assertThat(service.seed(List.of(seeded, other, sapSeed), "seed")).isZero();
        assertThat(store.saves()).isEqualTo(saves);
        assertThatThrownBy(() -> service.seed(List.of(), " ")).hasMessageContaining("actor");
    }

    @Test
    void needsItsCollaborators() {
        assertThatThrownBy(() -> new InstrumentService(null, agents)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new InstrumentService(store, null)).isInstanceOf(NullPointerException.class);
    }
}
