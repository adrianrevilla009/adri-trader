package com.adrianrevilla.trading.data.application.port.out;

import com.adrianrevilla.trading.data.domain.FxRate;
import java.util.List;

/** Output port: where the daily exchange rates are stored (ADR-0035). One series per pair of currencies. */
public interface FxRateRepository {
    /** Inserts or replaces the rate of each day. Idempotent. */
    void upsert(String from, String to, List<FxRate> rates);

    /** The whole series of the pair in date order: {@code to} per one {@code from}. Empty when never loaded. */
    List<FxRate> series(String from, String to);
}
