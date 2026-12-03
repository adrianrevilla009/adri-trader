package com.adrianrevilla.trading.core.domain;

import java.math.BigDecimal;

/** Cost of crossing the market, shared by the backtest and the simulated broker so both price alike. */
public interface ExecutionCosts {
    /** Fraction by which the execution price moves against the trader, per side. */
    BigDecimal adverseFraction(Isin isin);

    /**
     * Fixed fee per execution, in the base currency (ADR-0041). eToro charges it on top of a purchase and takes it from
     * the proceeds of a sale. Zero when there is none.
     */
    default BigDecimal fixedFee(Isin isin) {
        return BigDecimal.ZERO;
    }
}
