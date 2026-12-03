package com.adrianrevilla.trading.data.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Bar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CurrencyConverterTest {
    private static Bar bar(String date, String o, String h, String l, String c, long volume) {
        return new Bar(LocalDate.parse(date), new BigDecimal(o), new BigDecimal(h), new BigDecimal(l),
                new BigDecimal(c), volume, LocalDate.parse(date).plusDays(1));
    }

    private static FxRate rate(String date, String r) {
        return new FxRate(LocalDate.parse(date), new BigDecimal(r));
    }

    @Test
    void multipliesEveryPriceByTheRateOfTheDayAndKeepsVolumeAndAvailability() {
        var out = CurrencyConverter.convert(List.of(bar("2025-03-03", "10", "12", "9", "11", 500)),
                List.of(rate("2025-03-03", "1.08")));

        assertThat(out).singleElement().satisfies(b -> {
            assertThat(b.open()).isEqualByComparingTo("10.8");
            assertThat(b.high()).isEqualByComparingTo("12.96");
            assertThat(b.low()).isEqualByComparingTo("9.72");
            assertThat(b.close()).isEqualByComparingTo("11.88");
            assertThat(b.volume()).isEqualTo(500);
            assertThat(b.availableOn()).isEqualTo(LocalDate.parse("2025-03-04"));
            assertThat(b.close().scale()).isEqualTo(6);
        });
    }

    @Test
    void aDayWithoutARateUsesTheLastRateBeforeIt() {
        var out = CurrencyConverter.convert(
                List.of(bar("2025-03-07", "1", "1", "1", "10", 1), bar("2025-03-10", "1", "1", "1", "10", 1),
                        bar("2025-03-11", "1", "1", "1", "10", 1)),
                List.of(rate("2025-03-07", "1.00"), rate("2025-03-11", "2.00"))); // rates skip the Monday

        assertThat(out).extracting(b -> b.close().toPlainString()).containsExactly("10.000000", "10.000000",
                "20.000000");
    }

    @Test
    void aBarBeforeTheFirstRateIsDroppedNotGuessed() {
        var out = CurrencyConverter.convert(
                List.of(bar("2025-03-03", "1", "1", "1", "10", 1), bar("2025-03-05", "1", "1", "1", "10", 1)),
                List.of(rate("2025-03-04", "2.00")));

        assertThat(out).extracting(Bar::date).containsExactly(LocalDate.parse("2025-03-05"));
        assertThat(CurrencyConverter.convert(List.of(bar("2025-03-03", "1", "1", "1", "10", 1)), List.of())).isEmpty();
        assertThat(CurrencyConverter.convert(List.of(), List.of(rate("2025-03-03", "2")))).isEmpty();
    }

    @Test
    void aRateIsAlwaysPositive() {
        assertThatThrownBy(() -> rate("2025-03-03", "0")).hasMessageContaining("positive");
        assertThatThrownBy(() -> rate("2025-03-03", "-1.2")).hasMessageContaining("positive");
        assertThatThrownBy(() -> new FxRate(null, BigDecimal.ONE)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new FxRate(LocalDate.parse("2025-03-03"), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void anOhlcBarStaysConsistentAfterTheConversion() {
        var out = CurrencyConverter.convert(List.of(bar("2025-03-03", "10.03", "10.5", "9.9", "10.2", 1)),
                List.of(rate("2025-03-03", "0.9231")));
        var b = out.get(0);
        assertThat(b.high()).isGreaterThanOrEqualTo(b.open().max(b.close()));
        assertThat(b.low()).isLessThanOrEqualTo(b.open().min(b.close()));
    }
}
