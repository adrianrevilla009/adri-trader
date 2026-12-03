package com.adrianrevilla.trading.data.domain;

import com.adrianrevilla.trading.core.domain.Bar;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns the bars of an instrument into the base currency of the bot (ADR-0035). Each price is multiplied by the rate of
 * the same day; when the market of the currency was closed that day, the last rate before it is used (a weekend or a
 * holiday does not break the series). A bar earlier than the first known rate is dropped: it cannot be priced, and the
 * caller sees fewer bars instead of a wrong one. Volume is a count of shares and is not converted.
 */
public final class CurrencyConverter {
    /** Prices keep six decimals, as the stored series do. */
    private static final int SCALE = 6;

    private CurrencyConverter() {
    }

    /**
     * @param bars in date order
     * @param rates in date order: units of the base currency per unit of the currency of the bars
     */
    public static List<Bar> convert(List<Bar> bars, List<FxRate> rates) {
        List<Bar> out = new ArrayList<>(bars.size());
        int next = 0;
        FxRate current = null;
        for (Bar b : bars) {
            while (next < rates.size() && !rates.get(next).date().isAfter(b.date())) {
                current = rates.get(next++);
            }
            if (current == null) {
                continue;
            }
            BigDecimal r = current.rate();
            out.add(new Bar(b.date(), scale(b.open(), r), scale(b.high(), r), scale(b.low(), r), scale(b.close(), r),
                    b.volume(), b.availableOn()));
        }
        return out;
    }

    private static BigDecimal scale(BigDecimal price, BigDecimal rate) {
        return price.multiply(rate).setScale(SCALE, RoundingMode.HALF_UP);
    }
}
