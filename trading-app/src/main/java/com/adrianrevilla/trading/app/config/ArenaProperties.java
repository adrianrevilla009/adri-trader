package com.adrianrevilla.trading.app.config;

import com.adrianrevilla.trading.core.domain.CapitalPolicy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The nightly arena (prefix {@code trading.arena}).
 *
 * @param capital virtual capital of each arena agent; empty (the default) means the smallest capital the rules accept
 *     ({@link CapitalPolicy#minimumCapital()})
 * @param startDate first day the agents trade; empty means "from the start of the data"
 */
@ConfigurationProperties("trading.arena")
public record ArenaProperties(
        boolean enabled,
        @DefaultValue("") String benchmark,
        BigDecimal capital,
        @DefaultValue("reports/arena") String reportDir,
        @DefaultValue("") String startDate) {

    public ArenaProperties {
        if (capital != null && capital.signum() <= 0) {
            throw new IllegalArgumentException("trading.arena.capital must be positive");
        }
        if (enabled && benchmark.isBlank()) {
            throw new IllegalArgumentException("trading.arena.benchmark is required when the arena is enabled");
        }
        if (!startDate.isBlank()) {
            LocalDate.parse(startDate); // fails the start with a clear message if it is not yyyy-MM-dd
        }
    }

    /** The configured capital, or the smallest one the policy accepts when none is configured. */
    public BigDecimal capitalOrMinimum(CapitalPolicy policy) {
        Objects.requireNonNull(policy, "policy");
        return capital != null ? capital : policy.minimumCapital();
    }

    public LocalDate start() {
        return startDate.isBlank() ? null : LocalDate.parse(startDate);
    }
}
