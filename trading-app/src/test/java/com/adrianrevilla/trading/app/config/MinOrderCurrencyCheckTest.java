package com.adrianrevilla.trading.app.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MinOrderCurrencyCheckTest {
    @Test
    void noWarningWhenTheBaseIsTheDollar() {
        assertThat(MinOrderCurrencyCheck.warning("USD", BigDecimal.TEN)).isEmpty();
    }

    @Test
    void warnsWhenTheBaseIsAnotherCurrency() {
        assertThat(MinOrderCurrencyCheck.warning("EUR", BigDecimal.TEN)).get().asString()
                .contains("10 EUR").contains("10 USD");
    }
}
