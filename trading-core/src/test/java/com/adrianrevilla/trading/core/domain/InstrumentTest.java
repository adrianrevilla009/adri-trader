package com.adrianrevilla.trading.core.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class InstrumentTest {
    private static final Isin NVDA = new Isin("US67066G1040");

    private static Instrument stock(Long brokerId, boolean active) {
        return new Instrument(NVDA, "US", "USD", AssetType.STOCK, "NVIDIA", "Semiconductors", "NVDA", brokerId, active);
    }

    @Test
    void onlyAnActiveInstrumentWithABrokerIdIsTradable() {
        assertThat(stock(1137L, true).tradable()).isTrue();
        assertThat(stock(null, true).tradable()).isFalse();
        assertThat(stock(1137L, false).tradable()).isFalse();
        assertThat(stock(null, true).withBrokerId(1137L).tradable()).isTrue();
        assertThat(stock(1137L, true).withActive(false).tradable()).isFalse();
    }

    @Test
    void blanksBecomeEmptyAndTheTickerIsOptional() {
        var i = new Instrument(NVDA, "US", "USD", AssetType.STOCK, "  NVIDIA ", null, null, null, true);
        assertThat(i.name()).isEqualTo("NVIDIA");
        assertThat(i.sector()).isEmpty();
        assertThat(i.hasDataTicker()).isFalse();
        assertThat(stock(null, true).hasDataTicker()).isTrue();
    }

    @Test
    void rejectsWhatCannotBeRight() {
        assertThatThrownBy(() -> new Instrument(NVDA, "us", "USD", AssetType.STOCK, "n", "", "", null, true))
                .hasMessageContaining("exchange");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "usd", AssetType.STOCK, "n", "", "", null, true))
                .hasMessageContaining("currency");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "USD", AssetType.STOCK, " ", "", "", null, true))
                .hasMessageContaining("name is required");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "USD", AssetType.STOCK, "n".repeat(201), "", "", null, true))
                .hasMessageContaining("name is required");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "USD", AssetType.STOCK, "n", "s".repeat(61), "", null, true))
                .hasMessageContaining("sector");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "USD", AssetType.STOCK, "n", "", "NV DA", null, true))
                .hasMessageContaining("ticker");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "USD", AssetType.STOCK, "n", "", "", 0L, true))
                .hasMessageContaining("broker id");
        assertThatThrownBy(() -> new Instrument(NVDA, "US", "USD", null, "n", "", "", null, true))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Instrument(null, "US", "USD", AssetType.STOCK, "n", "", "", null, true))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void acceptsTheEdgesOfEachField() {
        var i = new Instrument(NVDA, "EURONEXT_PA", "EUR", AssetType.ETF, "n".repeat(200), "s".repeat(60),
                "^GSPC", 1L, false);
        assertThat(i.brokerId()).isEqualTo(1L);
        assertThat(i.withActive(true)).isNotEqualTo(i);
    }
}
