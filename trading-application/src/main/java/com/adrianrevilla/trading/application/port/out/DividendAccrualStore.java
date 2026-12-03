package com.adrianrevilla.trading.application.port.out;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Output port: the dividends each agent was entitled to (ADR-0037). Append-only like the rest of the ledger: a wrong entry
 * is corrected with another one, never edited. The amount is an ESTIMATE, gross, in the currency of the instrument: the
 * broker pays it net of withholding tax and how eToro reports it is not verified.
 */
public interface DividendAccrualStore {
    record Accrual(String agentId, Isin isin, LocalDate exDate, BigDecimal units, BigDecimal amountPerShare,
                   BigDecimal grossAmount, String currency) {
    }

    /** @return true if it was stored, false if the agent already had an entitlement for that share and day */
    boolean saveIfAbsent(Accrual accrual);

    /** Every entitlement, oldest ex-dividend day first. */
    List<Accrual> findAll();
}
