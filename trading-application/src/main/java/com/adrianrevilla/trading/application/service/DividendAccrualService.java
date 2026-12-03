package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.AccrueDividends;
import com.adrianrevilla.trading.application.port.out.DividendAccrualStore;
import com.adrianrevilla.trading.application.port.out.DividendHoldings;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.data.application.port.out.DividendRepository;
import com.adrianrevilla.trading.data.domain.StoredDividend;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * For every dividend whose ex-dividend day has passed, records what each agent was entitled to: the units it held before
 * that day times the amount per share (ADR-0037). The amount is gross and an ESTIMATE; the cash the broker really pays
 * is net of withholding tax and is not read yet. Idempotent: running it again records nothing twice.
 */
public class DividendAccrualService implements AccrueDividends {
    private static final Logger LOG = LoggerFactory.getLogger(DividendAccrualService.class);
    private static final int AMOUNT_SCALE = 6;

    private final DividendRepository dividends;
    private final DividendHoldings holdings;
    private final DividendAccrualStore store;
    private final Alerter alerter;
    private final Clock clock;
    private final int windowDays;

    /** @param windowDays how many days back to look at ex-dividend days (the older ones were accrued by earlier runs) */
    public DividendAccrualService(DividendRepository dividends, DividendHoldings holdings, DividendAccrualStore store,
            Alerter alerter, Clock clock, int windowDays) {
        if (windowDays < 1) {
            throw new IllegalArgumentException("windowDays must be at least 1");
        }
        this.dividends = Objects.requireNonNull(dividends, "dividends");
        this.holdings = Objects.requireNonNull(holdings, "holdings");
        this.store = Objects.requireNonNull(store, "store");
        this.alerter = Objects.requireNonNull(alerter, "alerter");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.windowDays = windowDays;
    }

    @Override
    public int run() {
        LocalDate today = LocalDate.now(clock);
        int added = 0;
        for (StoredDividend d : dividends.findBetween(today.minusDays(windowDays), today)) {
            for (Map.Entry<String, BigDecimal> held : holdings.unitsHeldBefore(d.isin(), d.exDate()).entrySet()) {
                if (held.getValue().signum() <= 0) {
                    continue;
                }
                BigDecimal gross = held.getValue().multiply(d.amountPerShare()).setScale(AMOUNT_SCALE,
                        RoundingMode.HALF_UP);
                if (gross.signum() <= 0) {
                    continue; // a fraction of a share too small to be worth a cent: nothing to record
                }
                var accrual = new DividendAccrualStore.Accrual(held.getKey(), d.isin(), d.exDate(), held.getValue(),
                        d.amountPerShare(), gross, d.currency());
                if (store.saveIfAbsent(accrual)) {
                    added++;
                    LOG.info("Dividend {} ex {}: agent {} was entitled to about {} {} (gross, estimate)", d.isin().value(),
                            d.exDate(), held.getKey(), gross.toPlainString(), d.currency());
                    alerter.alert(Alerter.Level.INFO, "Dividend of " + d.isin().value() + " (ex " + d.exDate() + "): agent "
                            + held.getKey() + " is entitled to about " + gross.toPlainString() + " " + d.currency()
                            + " gross (estimate; the broker pays it net of withholding tax)");
                }
            }
        }
        return added;
    }
}
