package com.adrianrevilla.trading.data.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/** One daily exchange rate: how many units of the target currency one unit of the source currency bought that day. */
public record FxRate(LocalDate date, BigDecimal rate) {
    public FxRate {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(rate, "rate");
        if (rate.signum() <= 0) {
            throw new IllegalArgumentException("an exchange rate must be positive: " + rate);
        }
    }
}
