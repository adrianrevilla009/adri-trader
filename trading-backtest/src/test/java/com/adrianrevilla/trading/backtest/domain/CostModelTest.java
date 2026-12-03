package com.adrianrevilla.trading.backtest.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CostModelTest {
    private static final Isin EUR_ETF = new Isin("IE00B4L5Y983");
    private static final Isin US_STOCK = new Isin("US0378331005");

    @Test
    void halfTheSpreadPlusSlippagePerSide() {
        assertThat(CostModel.of("10", "5").adverseFraction(EUR_ETF)).isEqualByComparingTo("0.0010");
    }

    @Test
    void conversionFeeOnlyForInstrumentsInAnotherCurrency() {
        var m = new CostModel(new BigDecimal("10"), Map.of(), new BigDecimal("5"), new BigDecimal("75"), Set.of(US_STOCK),
                BigDecimal.ZERO, Map.of());

        assertThat(m.adverseFraction(US_STOCK)).isEqualByComparingTo("0.0085");
        assertThat(m.adverseFraction(EUR_ETF)).isEqualByComparingTo("0.0010");
    }

    @Test
    void perInstrumentSpreadOverridesTheDefault() {
        var m = new CostModel(new BigDecimal("10"), Map.of(US_STOCK, new BigDecimal("2")), BigDecimal.ZERO, BigDecimal.ZERO,
                Set.of(), BigDecimal.ZERO, Map.of());

        assertThat(m.adverseFraction(US_STOCK)).isEqualByComparingTo("0.0001");
    }

    @Test
    void negativeCostsAreRejected() {
        assertThatThrownBy(() -> CostModel.of("-1", "0")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fixedFeeIsPerInstrumentWithADefault() {
        var m = new CostModel(BigDecimal.ZERO, Map.of(), BigDecimal.ZERO, BigDecimal.ZERO, Set.of(), BigDecimal.ONE,
                Map.of(EUR_ETF, BigDecimal.ZERO));

        assertThat(m.fixedFee(US_STOCK)).isEqualByComparingTo("1");
        assertThat(m.fixedFee(EUR_ETF)).isEqualByComparingTo("0");
        assertThat(m.adverseFraction(US_STOCK)).isEqualByComparingTo("0");
    }
}
