package com.adrianrevilla.trading.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.app.config.ScalingProperties;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ScalingPropertiesTest {
    @Test
    void theValuesBecomeTheDomainPolicy() {
        var policy = new ScalingProperties(new BigDecimal("500"), new BigDecimal("1.5"), 30).policy();
        assertThat(policy.maxCapitalPerAgent()).isEqualByComparingTo("500");
        assertThat(policy.maxGrowthFactor()).isEqualByComparingTo("1.5");
        assertThat(policy.minDaysBetweenSteps()).isEqualTo(30);
    }

    @Test
    void nonsenseSettingsStopTheApplicationFromStarting() {
        var zeroCeiling = new ScalingProperties(BigDecimal.ZERO, new BigDecimal("2"), 90);
        assertThatThrownBy(zeroCeiling::policy).isInstanceOf(IllegalArgumentException.class);
        var shrinking = new ScalingProperties(new BigDecimal("1000"), new BigDecimal("0.5"), 90);
        assertThatThrownBy(shrinking::policy).isInstanceOf(IllegalArgumentException.class);
        var negativeDays = new ScalingProperties(new BigDecimal("1000"), new BigDecimal("2"), -1);
        assertThatThrownBy(negativeDays::policy).isInstanceOf(IllegalArgumentException.class);
    }
}
