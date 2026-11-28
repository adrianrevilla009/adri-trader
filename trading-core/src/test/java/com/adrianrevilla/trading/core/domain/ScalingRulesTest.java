package com.adrianrevilla.trading.core.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The scaling limits of ADR-0033: ceiling, biggest jump and least days between steps, all configurable. */
class ScalingRulesTest {
    private static final Isin ISIN = new Isin("IE00B4L5Y983");
    private static final ScalingPolicy SCALING = new ScalingPolicy(new BigDecimal("1000"), new BigDecimal("2"), 90);
    private static final CapitalPolicy POLICY = new CapitalPolicy(BigDecimal.TEN, new BigDecimal("0.25"), SCALING);

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    private static AgentConfig agent(String capital, EscalationStep... steps) {
        return AgentConfig.create("a", "t", Map.of(), List.of(ISIN), n(capital), List.of(steps), TradingMode.DEMO, POLICY);
    }

    private static EscalationStep step(int days, String capital) {
        return new EscalationStep(days, n(capital));
    }

    // ---- the policy itself

    @Test
    void thePolicyRejectsNonsenseButAcceptsTheEdges() {
        assertThatThrownBy(() -> new ScalingPolicy(BigDecimal.ZERO, n("2"), 90)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScalingPolicy(n("-1"), n("2"), 90)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScalingPolicy(n("100"), n("0.99"), 90)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScalingPolicy(n("100"), n("2"), -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScalingPolicy(null, n("2"), 90)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ScalingPolicy(n("100"), null, 90)).isInstanceOf(NullPointerException.class);
        assertThat(new ScalingPolicy(n("0.01"), BigDecimal.ONE, 0).minDaysBetweenSteps()).isZero();
    }

    @Test
    void theCeilingIsInclusive() {
        SCALING.checkCeiling(n("1000"));
        assertThatThrownBy(() -> SCALING.checkCeiling(n("1000.01"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum per agent 1000");
    }

    @Test
    void theBiggestJumpIsInclusiveAndLoweringIsAlwaysFine() {
        SCALING.checkGrowth(n("40"), n("80"));
        SCALING.checkGrowth(n("80"), n("40"));
        SCALING.checkGrowth(n("40"), n("40"));
        assertThatThrownBy(() -> SCALING.checkGrowth(n("40"), n("80.01"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than 2 times 40").hasMessageContaining("most allowed in one step is 80");
        // a factor of 1 means no growth at all
        var frozen = new ScalingPolicy(n("1000"), BigDecimal.ONE, 0);
        frozen.checkGrowth(n("40"), n("40"));
        assertThatThrownBy(() -> frozen.checkGrowth(n("40"), n("40.01"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unlimitedHasNoPracticalLimit() {
        var any = ScalingPolicy.unlimited();
        any.checkCeiling(n("99999999999999999999"));
        any.checkGrowth(n("40"), n("40000000"));
        assertThat(any.minDaysBetweenSteps()).isZero();
        assertThat(new CapitalPolicy(BigDecimal.TEN, new BigDecimal("0.25")).scaling()).isEqualTo(any);
    }

    // ---- inside an agent

    @Test
    void theCapitalCannotPassTheCeiling() {
        assertThat(agent("1000").capital()).isEqualByComparingTo("1000");
        assertThatThrownBy(() -> agent("1000.01")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum per agent");
    }

    @Test
    void stepsMustBeFarEnoughApartAndEachMayAtMostDouble() {
        assertThat(agent("40", step(90, "80")).steps()).hasSize(1);
        assertThatThrownBy(() -> agent("40", step(89, "80"))).hasMessageContaining("at least 90 days apart");
        assertThatThrownBy(() -> agent("40", step(90, "80.01"))).hasMessageContaining("more than 2 times 40");
        assertThat(agent("40", step(90, "80"), step(180, "160")).steps()).hasSize(2);
        assertThatThrownBy(() -> agent("40", step(90, "80"), step(179, "160"))).hasMessageContaining("at least 90 days apart");
        assertThatThrownBy(() -> agent("40", step(90, "80"), step(180, "160.01")))
                .hasMessageContaining("more than 2 times 80");
        // within the jump but above the ceiling
        assertThatThrownBy(() -> agent("600", step(90, "1001"))).hasMessageContaining("maximum per agent");
        assertThat(agent("600", step(90, "1000")).steps()).hasSize(1);
    }

    @Test
    void raisingTheCapitalByHandIsBoundedByTheSameJump() {
        var a = agent("40");
        assertThat(a.withCapital(n("80"), POLICY).capital()).isEqualByComparingTo("80");
        assertThatThrownBy(() -> a.withCapital(n("81"), POLICY)).hasMessageContaining("more than 2 times 40");
        assertThat(agent("80").withCapital(n("40"), POLICY).capital()).isEqualByComparingTo("40");
    }

    @Test
    void theNextStepIsTheFirstOneAboveTheCapital() {
        assertThat(agent("40").nextStep()).isEmpty();
        assertThat(agent("40", step(90, "80"), step(180, "160")).nextStep()).contains(step(90, "80"));
    }

    @Test
    void escalatingMovesToTheNextStepAndDropsTheOnesAlreadyReached() {
        var a = agent("40", step(90, "80"), step(180, "160"));
        var up = a.escalated(step(90, "80"), POLICY);
        assertThat(up.capital()).isEqualByComparingTo("80");
        assertThat(up.steps()).containsExactly(step(180, "160"));
        assertThat(up.nextStep()).contains(step(180, "160"));
        assertThat(up.escalated(step(180, "160"), POLICY).steps()).isEmpty();
        assertThat(a.capital()).isEqualByComparingTo("40"); // the original is untouched
        // the rest of the agent can still be changed afterwards
        assertThat(AgentConfig.restore("a", "t", Map.of(), List.of(ISIN), up.capital(), up.steps(), TradingMode.DEMO,
                AgentRunState.ACTIVE, POLICY)).isEqualTo(up);
    }

    @Test
    void onlyTheNextStepCanBeConfirmed() {
        var a = agent("40", step(90, "80"), step(180, "160"));
        assertThatThrownBy(() -> a.escalated(step(180, "160"), POLICY)).hasMessageContaining("not the next step");
        assertThatThrownBy(() -> a.escalated(step(90, "81"), POLICY)).hasMessageContaining("not the next step");
        assertThatThrownBy(() -> agent("40").escalated(step(90, "80"), POLICY)).hasMessageContaining("not the next step");
    }

    @Test
    void whatIsAlreadyStoredLoadsEvenIfTheLimitsAreTighterNow() {
        var loose = CapitalPolicy.class.cast(POLICY.withoutScaling());
        var big = AgentConfig.restore("a", "t", Map.of(), List.of(ISIN), n("5000"), List.of(step(10, "9000")),
                TradingMode.DEMO, AgentRunState.ACTIVE, loose);
        assertThat(big.capital()).isEqualByComparingTo("5000");
        assertThatThrownBy(() -> AgentConfig.restore("a", "t", Map.of(), List.of(ISIN), n("5000"), List.of(),
                TradingMode.DEMO, AgentRunState.ACTIVE, POLICY)).isInstanceOf(IllegalArgumentException.class);
        assertThat(loose.minimumCapital()).isEqualByComparingTo(POLICY.minimumCapital());
    }
}
