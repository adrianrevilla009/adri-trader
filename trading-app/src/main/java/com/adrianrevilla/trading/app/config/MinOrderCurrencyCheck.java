package com.adrianrevilla.trading.app.config;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/**
 * eToro's minimum order is 10 USD, but {@code trading.etoro.min-order-amount} is compared in the base currency
 * (ADR-0035). With a base other than USD the two are different amounts, and the bot has no rate at start to convert them:
 * it warns instead of guessing, so the person sets the figure knowingly.
 */
@Configuration
public class MinOrderCurrencyCheck {
    private static final Logger LOG = LoggerFactory.getLogger(MinOrderCurrencyCheck.class);

    /** @return the warning to give, empty when the minimum is expressed in USD already */
    static Optional<String> warning(String baseCurrency, java.math.BigDecimal minOrderAmount) {
        if (baseCurrency.equals("USD")) {
            return Optional.empty();
        }
        return Optional.of("trading.etoro.min-order-amount is " + minOrderAmount.toPlainString() + " " + baseCurrency
                + " but eToro's minimum order is 10 USD: make sure that amount is at least 10 USD in " + baseCurrency
                + " today (with a currency worth less than the dollar, such as DKK or PLN, 10 is not enough)");
    }

    private final CurrencyProperties currency;
    private final EtoroProperties etoro;

    public MinOrderCurrencyCheck(CurrencyProperties currency, EtoroProperties etoro) {
        this.currency = currency;
        this.etoro = etoro;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        warning(currency.base(), etoro.minOrderAmount()).ifPresent(LOG::warn);
    }
}
