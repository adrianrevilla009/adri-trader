package com.adrianrevilla.trading.tax.domain;

import java.util.List;

/** Puts the trades of an account in another currency into euros with the official rate of the day of each trade (ADR-0039). */
public final class TaxTradeConverter {
    private TaxTradeConverter() {}

    /** @throws OfficialRates.MissingOfficialRate when a trade has no usable official rate */
    public static List<TaxTrade> toEur(List<TaxTrade> trades, OfficialRates rates) {
        return trades.stream().map(t -> new TaxTrade(t.date(), t.isin(), t.side(), t.quantity(),
                rates.toEur(t.amountEur(), t.date()), rates.toEur(t.feeEur(), t.date()))).toList();
    }
}
