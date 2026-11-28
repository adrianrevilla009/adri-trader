package com.adrianrevilla.trading.app.config;

import com.adrianrevilla.trading.core.domain.ScalingPolicy;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How the capital of an agent may grow (prefix {@code trading.scaling}, ADR-0033). The defaults are the rules of
 * ADR-0008: at most double, no sooner than 90 days after the start or the previous step. The ceiling is the "tope
 * fijado por el usuario": choose it yourself with TRADING_SCALING_MAX_CAPITAL before putting real money in.
 *
 * @param maxCapitalPerAgent ceiling of the capital of one agent, in EUR
 * @param maxGrowthFactor the most one step (or raise) may multiply the capital by
 * @param minDaysBetweenSteps the least days between two steps (the first counts from the start of the agent)
 */
@ConfigurationProperties("trading.scaling")
public record ScalingProperties(
        @DefaultValue("1000") BigDecimal maxCapitalPerAgent,
        @DefaultValue("2") BigDecimal maxGrowthFactor,
        @DefaultValue("90") int minDaysBetweenSteps) {

    /** The domain policy; throws if the settings make no sense, so the application does not start with them. */
    public ScalingPolicy policy() {
        return new ScalingPolicy(maxCapitalPerAgent, maxGrowthFactor, minDaysBetweenSteps);
    }
}
