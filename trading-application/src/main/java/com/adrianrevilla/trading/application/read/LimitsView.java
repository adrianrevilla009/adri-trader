package com.adrianrevilla.trading.application.read;

import java.math.BigDecimal;

/**
 * Limits the screen shows so a person does not have to guess them: they are enforced by the server anyway.
 *
 * @param maxCapitalPerAgent ceiling of the capital of one agent (ADR-0033)
 * @param maxGrowthFactor the most a capital may be multiplied by in one step or raise
 * @param minDaysBetweenSteps the least days between two escalation steps (the first counts from the start)
 */
public record LimitsView(BigDecimal minimumCapital, BigDecimal minOrderAmount, BigDecimal maxWeightPerAsset,
                         BigDecimal maxCapitalPerAgent, BigDecimal maxGrowthFactor, int minDaysBetweenSteps) {
}
