package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.application.port.in.QueryTaxReport;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.tax.domain.OfficialRates;
import com.adrianrevilla.trading.tax.domain.TaxTrade;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class TaxReportServiceTest {
    private static final Isin ISIN = new Isin("IE00B4L5Y983");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC);

    private static TaxTrade t(String date, TaxTrade.Side side, String amount) {
        return new TaxTrade(LocalDate.parse(date), ISIN, side, BigDecimal.TEN, new BigDecimal(amount), BigDecimal.ZERO);
    }

    @Test
    void reportsTheSalesOfTheYearInEuros() {
        var service = new TaxReportService(agent -> List.of(t("2025-03-03", TaxTrade.Side.BUY, "100"),
                t("2026-03-03", TaxTrade.Side.SELL, "120")), CLOCK);

        var view = service.report("a1", 2026);

        assertThat(view.sales()).singleElement().satisfies(l -> assertThat(l.gainLossEur()).isEqualByComparingTo("20.00"));
        assertThat(view.netComputableEur()).isEqualByComparingTo("20.00");
        assertThat(view.notice()).contains("not tax advice");
        assertThat(service.report("a1", 2025).sales()).isEmpty();
    }

    @Test
    void aMissingOfficialRateMakesTheReportUnavailableNotEstimated() {
        var service = new TaxReportService(agent -> {
            throw new OfficialRates.MissingOfficialRate("USD", LocalDate.parse("2026-03-03"));
        }, CLOCK);

        assertThatThrownBy(() -> service.report("a1", 2026)).isInstanceOf(QueryTaxReport.ReportUnavailableException.class)
                .hasMessageContaining("USD");
    }

    @Test
    void implausibleYearsAreRejected() {
        var service = new TaxReportService(agent -> List.of(), CLOCK);

        assertThatThrownBy(() -> service.report("a1", 1999)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.report("a1", 2027)).isInstanceOf(IllegalArgumentException.class);
    }
}
