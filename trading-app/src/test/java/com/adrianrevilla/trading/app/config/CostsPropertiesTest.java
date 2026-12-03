package com.adrianrevilla.trading.app.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CostsPropertiesTest {
    private static final Isin US = new Isin("US0378331005");
    private static final Isin EU = new Isin("IE00B4L5Y983");

    @Test
    void buildsTheModelWithTheConversionFeeOnlyOnConvertedInstruments() {
        var model = new CostsProperties(new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("75"), Map.of())
                .toModel(Set.of(US));

        assertThat(model.adverseFraction(US)).isEqualByComparingTo("0.0085");
        assertThat(model.adverseFraction(EU)).isEqualByComparingTo("0.0010");
    }

    @Test
    void spreadOverrideIsReadByIsin() {
        var model = new CostsProperties(new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO,
                Map.of("us0378331005", new BigDecimal("2"))).toModel(Set.of());

        assertThat(model.adverseFraction(US)).isEqualByComparingTo("0.0001");
    }

    @Test
    void outOfRangeValuesFailTheStart() {
        assertThatThrownBy(() -> new CostsProperties(new BigDecimal("-1"), BigDecimal.ZERO, BigDecimal.ZERO, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CostsProperties(BigDecimal.ONE, BigDecimal.ZERO, new BigDecimal("5000"), Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
