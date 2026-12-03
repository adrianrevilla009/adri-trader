package com.adrianrevilla.trading.backtest.domain;

import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

/**
 * Execution costs, all configurable (ADR-0004, ADR-0038). Commission is 0 on eToro real ETFs and stocks, so the cost is
 * half the spread (per instrument, in basis points) plus an extra slippage between decision price and execution price,
 * plus, for the instruments that trade in another currency than the account, the currency conversion fee per side.
 *
 * @param conversionBps fee per side of changing currency (basis points of the amount); 0 = none charged
 * @param convertedInstruments instruments whose currency differs from the account currency (they pay the conversion fee)
 * @param defaultFixedFee fixed fee per execution in the base currency (ADR-0041); 0 = none
 * @param fixedFeeByInstrument fixed fee per ISIN, replaces the default (0 for the instruments that do not pay it)
 */
public record CostModel(BigDecimal defaultSpreadBps, Map<Isin, BigDecimal> spreadBpsByInstrument, BigDecimal slippageBps,
        BigDecimal conversionBps, Set<Isin> convertedInstruments, BigDecimal defaultFixedFee,
        Map<Isin, BigDecimal> fixedFeeByInstrument)
        implements com.adrianrevilla.trading.core.domain.ExecutionCosts {

    public CostModel {
        spreadBpsByInstrument = Map.copyOf(spreadBpsByInstrument);
        convertedInstruments = Set.copyOf(convertedInstruments);
        fixedFeeByInstrument = Map.copyOf(fixedFeeByInstrument);
        if (defaultSpreadBps.signum() < 0 || slippageBps.signum() < 0 || conversionBps.signum() < 0
                || defaultFixedFee.signum() < 0 || fixedFeeByInstrument.values().stream().anyMatch(f -> f.signum() < 0)) {
            throw new IllegalArgumentException("costs cannot be negative");
        }
    }

    public static CostModel of(String spreadBps, String slippageBps) {
        return new CostModel(new BigDecimal(spreadBps), Map.of(), new BigDecimal(slippageBps), BigDecimal.ZERO, Set.of(),
                BigDecimal.ZERO, Map.of());
    }

    public static CostModel none() {
        return of("0", "0");
    }

    @Override
    public BigDecimal adverseFraction(Isin isin) {
        BigDecimal spread = spreadBpsByInstrument.getOrDefault(isin, defaultSpreadBps);
        BigDecimal conversion = convertedInstruments.contains(isin) ? conversionBps : BigDecimal.ZERO;
        return spread.divide(BigDecimal.valueOf(2)).add(slippageBps).add(conversion).divide(BigDecimal.valueOf(10_000));
    }

    @Override
    public BigDecimal fixedFee(Isin isin) {
        return fixedFeeByInstrument.getOrDefault(isin, defaultFixedFee);
    }
}
