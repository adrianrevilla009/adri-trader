package com.adrianrevilla.trading.data.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * A cash dividend announced for one share: the day it goes ex-dividend (whoever holds the share before that day is
 * entitled to it) and the amount for each share, in the currency of the instrument (ADR-0037).
 */
public record Dividend(LocalDate exDate, BigDecimal amountPerShare) {
    public Dividend {
        Objects.requireNonNull(exDate, "exDate");
        Objects.requireNonNull(amountPerShare, "amountPerShare");
        if (amountPerShare.signum() <= 0) {
            throw new IllegalArgumentException("a dividend must be positive: " + amountPerShare);
        }
    }
}
