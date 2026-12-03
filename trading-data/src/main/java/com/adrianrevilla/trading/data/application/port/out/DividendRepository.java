package com.adrianrevilla.trading.data.application.port.out;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.domain.Dividend;
import com.adrianrevilla.trading.data.domain.StoredDividend;
import java.time.LocalDate;
import java.util.List;

/** Output port: where the dividends of the instruments are stored (ADR-0037). */
public interface DividendRepository {
    /**
     * Stores the dividends that are not stored yet; one that is already there is left as it was (an accrual may have been
     * made from it). Idempotent.
     *
     * @return how many were new
     * @throws IllegalArgumentException when the instrument is not in the catalogue tables yet (its bars come first)
     */
    int saveNew(Isin isin, List<Dividend> dividends);

    /** The dividends whose ex-dividend day is in {@code [from, to]}, in date order. */
    List<StoredDividend> findBetween(LocalDate from, LocalDate to);
}
