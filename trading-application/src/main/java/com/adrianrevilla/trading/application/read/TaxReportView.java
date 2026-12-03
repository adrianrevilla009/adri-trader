package com.adrianrevilla.trading.application.read;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The sales of one agent in one year with the FIFO and two-month rule, in euros (ADR-0017, ADR-0039). An aid to contrast
 * with the broker statement, not a tax return: an adviser has to review it first.
 */
public record TaxReportView(int year, String notice, BigDecimal netComputableEur, BigDecimal totalDeferredEur,
        List<Line> sales) {
    public record Line(LocalDate date, String isin, BigDecimal quantity, BigDecimal proceedsEur, BigDecimal costBasisEur,
            BigDecimal gainLossEur, BigDecimal deferredLossEur, BigDecimal computableEur, boolean provisional) {
    }
}
