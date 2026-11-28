package com.adrianrevilla.trading.core.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * How fast and how far the capital of an agent may grow (ADR-0008, ADR-0033): a ceiling per agent, the biggest jump
 * from one capital to the next, and the least days between two steps. All three are configuration, not code.
 * Java: a record with validation in the constructor.
 *
 * @param maxCapitalPerAgent no agent may hold more capital than this, whatever its steps say
 * @param maxGrowthFactor each step (or raise) may multiply the capital by at most this much; 2 means "at most double"
 * @param minDaysBetweenSteps the first step comes at least this many days after the start and each next one this many
 *     days after the previous
 */
public record ScalingPolicy(BigDecimal maxCapitalPerAgent, BigDecimal maxGrowthFactor, int minDaysBetweenSteps) {
    private static final BigDecimal NO_LIMIT = BigDecimal.TEN.pow(29);

    public ScalingPolicy {
        Objects.requireNonNull(maxCapitalPerAgent, "maxCapitalPerAgent");
        Objects.requireNonNull(maxGrowthFactor, "maxGrowthFactor");
        if (maxCapitalPerAgent.signum() <= 0) {
            throw new IllegalArgumentException("maxCapitalPerAgent must be positive: " + maxCapitalPerAgent);
        }
        if (maxGrowthFactor.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalArgumentException("maxGrowthFactor must be at least 1: " + maxGrowthFactor);
        }
        if (minDaysBetweenSteps < 0) {
            throw new IllegalArgumentException("minDaysBetweenSteps cannot be negative: " + minDaysBetweenSteps);
        }
    }

    /** No ceiling, any jump, no waiting: for tests and for loading rows stored before a limit was tightened. */
    public static ScalingPolicy unlimited() {
        return new ScalingPolicy(NO_LIMIT, new BigDecimal("1000000000"), 0);
    }

    /** Throws when {@code to} is above the ceiling. */
    public void checkCeiling(BigDecimal to) {
        if (to.compareTo(maxCapitalPerAgent) > 0) {
            throw new IllegalArgumentException("capital " + to + " is above the maximum per agent " + maxCapitalPerAgent);
        }
    }

    /** Throws when going from {@code from} to {@code to} is a bigger jump than allowed; lowering is always fine. */
    public void checkGrowth(BigDecimal from, BigDecimal to) {
        BigDecimal biggest = from.multiply(maxGrowthFactor);
        if (to.compareTo(biggest) > 0) {
            throw new IllegalArgumentException("capital " + to + " is more than " + maxGrowthFactor.toPlainString()
                    + " times " + from + " (the most allowed in one step is " + biggest.stripTrailingZeros().toPlainString() + ")");
        }
    }
}
