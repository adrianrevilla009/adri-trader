package com.adrianrevilla.trading.adapter.out.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class EcbFxSourceTest {
    private static final String SAMPLE = """
            KEY,FREQ,CURRENCY,CURRENCY_DENOM,EXR_TYPE,EXR_SUFFIX,TIME_PERIOD,OBS_VALUE,OBS_STATUS,TITLE
            EXR.D.USD.EUR.SP00.A,D,USD,EUR,SP00,A,2026-06-04,1.1650,A,"US dollar/Euro, ECB reference rate"
            EXR.D.USD.EUR.SP00.A,D,USD,EUR,SP00,A,2026-06-05,1.1702,A,"US dollar/Euro, ECB reference rate"
            EXR.D.USD.EUR.SP00.A,D,USD,EUR,SP00,A,2026-06-06,,M,"US dollar/Euro, ECB reference rate"
            """;

    @Test
    void readsThePublishedRatesByColumnNameAndSkipsDaysWithoutValue() throws IOException {
        var rates = EcbFxSource.parse(SAMPLE);

        assertThat(rates).hasSize(2);
        assertThat(rates.get(1).date().toString()).isEqualTo("2026-06-05");
        assertThat(rates.get(1).rate()).isEqualByComparingTo("1.1702");
    }

    @Test
    void anUnknownLayoutFailsInsteadOfGuessing() {
        assertThatThrownBy(() -> EcbFxSource.parse("A,B\n1,2")).isInstanceOf(IOException.class);
    }

    @Test
    void onlyEuroToAnotherCurrencyIsServed() {
        var source = new EcbFxSource("https://example.invalid", 2020);

        assertThatThrownBy(() -> source.fetch("USD", "EUR")).isInstanceOf(IllegalArgumentException.class);
    }
}
