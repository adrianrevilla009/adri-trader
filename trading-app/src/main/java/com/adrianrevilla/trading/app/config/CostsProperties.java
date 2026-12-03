package com.adrianrevilla.trading.app.config;

import com.adrianrevilla.trading.backtest.domain.CostModel;
import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Execution costs of the arena and the backtest (prefix {@code trading.costs}, ADR-0038), in basis points. One place, so
 * both price alike.
 *
 * <p>Defaults: {@code spreadBps = 10} comes from ONE observation (eToro cost estimate of 100 USD of EUNL.DE: market
 * spread 0.1 USD; not known whether that is per side or round trip, and for one ETF only). {@code slippageBps = 5} is an
 * own assumption. {@code conversionBps = 0} because the fee of the user's account is not verified (eToro documents 75
 * bp between a EUR and a USD account); set it when it is known.
 *
 * @param fixedFee fixed fee per execution, in the base currency (ADR-0041): 1 was measured in the eToro demo for stocks and
 *     SXR8, and EUNL.DE had none; set {@code fixed-fee-by-isin} to 0 for the instruments that do not pay it
 * @param spreadBpsByIsin spread override per ISIN, in basis points
 * @param fixedFeeByIsin fixed fee override per ISIN
 */
@ConfigurationProperties("trading.costs")
public record CostsProperties(
        @DefaultValue("10") BigDecimal spreadBps,
        @DefaultValue("5") BigDecimal slippageBps,
        @DefaultValue("0") BigDecimal conversionBps,
        @DefaultValue("1") BigDecimal fixedFee,
        @DefaultValue Map<String, BigDecimal> spreadBpsByIsin,
        @DefaultValue Map<String, BigDecimal> fixedFeeByIsin) {

    public CostsProperties {
        for (BigDecimal v : new BigDecimal[] {spreadBps, slippageBps, conversionBps}) {
            if (v == null || v.signum() < 0 || v.compareTo(new BigDecimal("1000")) > 0) {
                throw new IllegalArgumentException("trading.costs values must be between 0 and 1000 basis points: " + v);
            }
        }
        if (fixedFee == null || fixedFee.signum() < 0 || fixedFee.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("trading.costs.fixed-fee must be between 0 and 100: " + fixedFee);
        }
        Map<String, BigDecimal> fees = new LinkedHashMap<>();
        fixedFeeByIsin.forEach((k, v) -> {
            if (v.signum() < 0 || v.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("trading.costs.fixed-fee-by-isin." + k + " out of range: " + v);
            }
            fees.put(new Isin(k.trim().toUpperCase(java.util.Locale.ROOT)).value(), v);
        });
        fixedFeeByIsin = Map.copyOf(fees);
        Map<String, BigDecimal> copy = new LinkedHashMap<>();
        spreadBpsByIsin.forEach((k, v) -> {
            if (v.signum() < 0 || v.compareTo(new BigDecimal("1000")) > 0) {
                throw new IllegalArgumentException("trading.costs.spread-bps-by-isin." + k + " out of range: " + v);
            }
            copy.put(new Isin(k.trim().toUpperCase(java.util.Locale.ROOT)).value(), v);
        });
        spreadBpsByIsin = Map.copyOf(copy);
    }

    /** @param converted instruments that trade in another currency than the account's */
    public CostModel toModel(Set<Isin> converted) {
        Map<Isin, BigDecimal> byIsin = new LinkedHashMap<>();
        spreadBpsByIsin.forEach((k, v) -> byIsin.put(new Isin(k), v));
        Map<Isin, BigDecimal> feeByIsin = new LinkedHashMap<>();
        fixedFeeByIsin.forEach((k, v) -> feeByIsin.put(new Isin(k), v));
        return new CostModel(spreadBps, byIsin, slippageBps, conversionBps, converted, fixedFee, feeByIsin);
    }
}
