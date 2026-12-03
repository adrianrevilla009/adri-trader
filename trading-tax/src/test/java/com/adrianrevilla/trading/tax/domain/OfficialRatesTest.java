package com.adrianrevilla.trading.tax.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OfficialRatesTest {
    private static final LocalDate FRI = LocalDate.parse("2026-06-05");
    private final OfficialRates usd = new OfficialRates("USD", Map.of(FRI, new BigDecimal("1.25")), 5);

    @Test
    void aWeekendUsesTheLastPublishedRate() {
        assertThat(usd.unitsPerEur(LocalDate.parse("2026-06-07"))).isEqualByComparingTo("1.25");
    }

    @Test
    void anOldRateOrNoRateIsMissingNotGuessed() {
        assertThatThrownBy(() -> usd.unitsPerEur(FRI.plusDays(6))).isInstanceOf(OfficialRates.MissingOfficialRate.class);
        assertThatThrownBy(() -> usd.unitsPerEur(FRI.minusDays(1))).isInstanceOf(OfficialRates.MissingOfficialRate.class);
    }

    @Test
    void convertsAmountsAndFeesToEuros() {
        var t = new TaxTrade(FRI, new Isin("US0378331005"), TaxTrade.Side.BUY, BigDecimal.ONE, new BigDecimal("125"),
                new BigDecimal("1.25"));

        var eur = TaxTradeConverter.toEur(List.of(t), usd).get(0);

        assertThat(eur.amountEur()).isEqualByComparingTo("100");
        assertThat(eur.feeEur()).isEqualByComparingTo("1");
    }

    @Test
    void rejectsNonPositiveRates() {
        assertThatThrownBy(() -> new OfficialRates("USD", Map.of(FRI, BigDecimal.ZERO), 5))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
