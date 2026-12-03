package com.adrianrevilla.trading.application.port.out;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/** Output port: what each agent held of a share the day before it went ex-dividend (ADR-0037). */
public interface DividendHoldings {
    /**
     * The units each agent held, counting only fills before the start of {@code exDate} (UTC), from the ledger. Agents that
     * held nothing, or sold it all, are not in the answer.
     */
    Map<String, BigDecimal> unitsHeldBefore(Isin isin, LocalDate exDate);
}
