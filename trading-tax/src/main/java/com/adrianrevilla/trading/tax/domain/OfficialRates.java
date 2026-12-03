package com.adrianrevilla.trading.tax.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * The official (ECB) reference rates of one currency: how many units of it one euro buys on each day the ECB published
 * (ADR-0039). The ECB does not publish on weekends and target holidays, so a day without a rate takes the last one
 * published before it; if that is more than {@code maxStaleDays} old the rate is missing and the tax ledger must not guess.
 */
public final class OfficialRates {
    private static final MathContext MC = MathContext.DECIMAL128;

    private final String currency;
    private final NavigableMap<LocalDate, BigDecimal> unitsPerEur;
    private final int maxStaleDays;

    public OfficialRates(String currency, Map<LocalDate, BigDecimal> unitsPerEur, int maxStaleDays) {
        if (maxStaleDays < 0) {
            throw new IllegalArgumentException("maxStaleDays cannot be negative");
        }
        unitsPerEur.values().forEach(r -> {
            if (r.signum() <= 0) {
                throw new IllegalArgumentException("an official rate must be positive: " + r);
            }
        });
        this.currency = currency;
        this.unitsPerEur = new TreeMap<>(unitsPerEur);
        this.maxStaleDays = maxStaleDays;
    }

    /** @throws MissingOfficialRate when there is no published rate on that day or in the {@code maxStaleDays} before it */
    public BigDecimal unitsPerEur(LocalDate day) {
        var e = unitsPerEur.floorEntry(day);
        if (e == null || e.getKey().plusDays(maxStaleDays).isBefore(day)) {
            throw new MissingOfficialRate(currency, day);
        }
        return e.getValue();
    }

    /** Converts an amount of this currency to euros with the rate of the day. */
    public BigDecimal toEur(BigDecimal amount, LocalDate day) {
        return amount.divide(unitsPerEur(day), MC);
    }

    public static final class MissingOfficialRate extends RuntimeException {
        public MissingOfficialRate(String currency, LocalDate day) {
            super("no official (ECB) " + currency + " rate for " + day + ": the tax ledger does not estimate it");
        }
    }
}
