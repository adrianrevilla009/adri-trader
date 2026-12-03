package com.adrianrevilla.trading.application.port.in;

import com.adrianrevilla.trading.application.read.TaxReportView;

/** Input port (read side): the tax report of an agent for one year. */
public interface QueryTaxReport {
    /**
     * @throws IllegalArgumentException when the year is not plausible
     * @throws ReportUnavailableException when it cannot be computed honestly (for example, an official rate is missing)
     */
    TaxReportView report(String agentId, int year);

    class ReportUnavailableException extends RuntimeException {
        public ReportUnavailableException(String message) {
            super(message);
        }
    }
}
