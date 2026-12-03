package com.adrianrevilla.trading.app.config;

import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The base currency of the bot (prefix {@code trading.currency}, ADR-0035): the one capital, order limits, risk,
 * valuation and prices are expressed in. It has to be the currency of the broker account, because the broker takes and
 * reports amounts in it. The eToro demo account is in USD (verified), so that is the default; use EUR for an account in euros.
 *
 * @param base ISO 4217 code, upper case
 */
@ConfigurationProperties("trading.currency")
public record CurrencyProperties(@DefaultValue("USD") String base) {
    private static final Pattern CODE = Pattern.compile("[A-Z]{3}");

    public CurrencyProperties {
        if (base == null || !CODE.matcher(base).matches()) {
            throw new IllegalArgumentException("trading.currency.base must be an ISO code of 3 upper case letters: " + base);
        }
    }
}
