package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.QueryTaxReport;
import com.adrianrevilla.trading.application.read.TaxReportView;
import com.adrianrevilla.trading.tax.application.port.out.TaxTradeSource;
import com.adrianrevilla.trading.tax.domain.OfficialRates;
import com.adrianrevilla.trading.tax.domain.TaxLedger;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** Computes the tax report of an agent from its executed trades, converted to euros with the ECB rates (ADR-0039). */
public class TaxReportService implements QueryTaxReport {
    static final String NOTICE = "Own records, not tax advice: an adviser must review this before a declaration "
            + "(ADR-0017). Not covered: carry-forward of losses, dividends and withholdings, rates above 200,000 EUR.";

    private final TaxTradeSource trades;
    private final Clock clock;

    public TaxReportService(TaxTradeSource trades, Clock clock) {
        this.trades = Objects.requireNonNull(trades, "trades");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public TaxReportView report(String agentId, int year) {
        LocalDate today = LocalDate.now(clock);
        if (year < 2000 || year > today.getYear()) {
            throw new IllegalArgumentException("year must be between 2000 and " + today.getYear() + ": " + year);
        }
        TaxLedger.Report report;
        try {
            report = new TaxLedger().compute(trades.trades(agentId), today);
        } catch (OfficialRates.MissingOfficialRate e) {
            throw new ReportUnavailableException(e.getMessage());
        }
        List<TaxReportView.Line> lines = report.year(year).stream().map(s -> new TaxReportView.Line(s.date(),
                s.isin().value(), s.quantity().setScale(8, RoundingMode.HALF_EVEN), money(s.proceeds()),
                money(s.costBasis()), money(s.gainLoss()), money(s.deferredLoss()), money(s.computable()),
                s.provisional())).toList();
        return new TaxReportView(year, NOTICE, money(report.netComputableOf(year)),
                money(report.year(year).stream().map(TaxLedger.Sale::deferredLoss).reduce(BigDecimal.ZERO, BigDecimal::add)),
                lines);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_EVEN);
    }
}
