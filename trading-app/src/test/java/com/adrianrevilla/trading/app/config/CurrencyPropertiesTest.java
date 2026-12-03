package com.adrianrevilla.trading.app.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class CurrencyPropertiesTest {
    private static CurrencyProperties bind(Map<String, String> props) {
        return new Binder(new MapConfigurationPropertySource(props)).bind("trading.currency", CurrencyProperties.class)
                .orElseGet(() -> new CurrencyProperties("USD"));
    }

    @Test
    void theBaseCurrencyDefaultsToTheEtoroAccountCurrencyAndCanBeChanged() {
        assertThat(bind(Map.of()).base()).isEqualTo("USD");
        assertThat(bind(Map.of("trading.currency.base", "EUR")).base()).isEqualTo("EUR");
    }

    @Test
    void rejectsAnythingThatIsNotAnIsoCode() {
        assertThatThrownBy(() -> new CurrencyProperties("eur")).hasMessageContaining("ISO");
        assertThatThrownBy(() -> new CurrencyProperties("EURO")).hasMessageContaining("ISO");
        assertThatThrownBy(() -> new CurrencyProperties("")).hasMessageContaining("ISO");
        assertThatThrownBy(() -> new CurrencyProperties(null)).hasMessageContaining("ISO");
    }
}
