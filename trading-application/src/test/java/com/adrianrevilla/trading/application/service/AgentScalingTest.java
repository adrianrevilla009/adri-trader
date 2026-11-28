package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.application.port.in.ManageAgents.AgentNotFoundException;
import com.adrianrevilla.trading.application.port.in.ManageAgents.CreateAgent;
import com.adrianrevilla.trading.application.port.in.ManageAgents.EscalationNotDueException;
import com.adrianrevilla.trading.application.port.in.ManageAgents.StepSpec;
import com.adrianrevilla.trading.application.port.in.ManageAgents.UpdateAgent;
import com.adrianrevilla.trading.core.domain.CapitalPolicy;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.core.domain.ScalingPolicy;
import com.adrianrevilla.trading.strategies.domain.BuiltinStrategies;
import com.adrianrevilla.trading.strategies.domain.StrategyCatalog;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Escalation by confirmation (ADR-0008, ADR-0033): the step is due by days since the agent was stored. */
class AgentScalingTest {
    private static final String A = "IE00B4L5Y983";
    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");

    private InMemoryAgentStore store;
    private AgentService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryAgentStore();
        var policy = new CapitalPolicy(BigDecimal.TEN, new BigDecimal("0.25"),
                new ScalingPolicy(new BigDecimal("1000"), new BigDecimal("2"), 90));
        service = new AgentService(store, new StrategyCatalog(BuiltinStrategies.all()), policy, Set.of(new Isin(A)),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void createWithTwoSteps() {
        service.create(new CreateAgent("t1", "trend", Map.of(), List.of(A), new BigDecimal("40"),
                List.of(new StepSpec(90, new BigDecimal("80")), new StepSpec(180, new BigDecimal("160")))), "alice");
    }

    private void startedDaysAgo(long days) {
        store.backdate("t1", NOW.minus(days, ChronoUnit.DAYS));
    }

    @Test
    void theLimitsAreExposedToTheScreen() {
        var l = service.limits();
        assertThat(l.maxCapitalPerAgent()).isEqualByComparingTo("1000");
        assertThat(l.maxGrowthFactor()).isEqualByComparingTo("2");
        assertThat(l.minDaysBetweenSteps()).isEqualTo(90);
        assertThat(l.minimumCapital()).isEqualByComparingTo("40");
    }

    @Test
    void creatingWithStepsThatBreakTheLimitsIsABadRequestAndStoresNothing() {
        assertThatThrownBy(() -> service.create(new CreateAgent("x1", "trend", Map.of(), List.of(A),
                new BigDecimal("40"), List.of(new StepSpec(30, new BigDecimal("60")))), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("90 days apart");
        assertThatThrownBy(() -> service.create(new CreateAgent("x1", "trend", Map.of(), List.of(A),
                new BigDecimal("40"), List.of(new StepSpec(90, new BigDecimal("100")))), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("more than 2 times");
        assertThat(store.findAll()).isEmpty();
    }

    @Test
    void aStepIsNotDueUntilItsDaysHavePassedAndThenRaisesTheCapitalWithAnAuditRow() {
        createWithTwoSteps();
        startedDaysAgo(89);
        assertThatThrownBy(() -> service.escalate("t1", "alice")).isInstanceOf(EscalationNotDueException.class)
                .hasMessageContaining("due after 90 days").hasMessageContaining("has 89 so far");
        assertThat(store.find("t1").orElseThrow().capital()).isEqualByComparingTo("40");

        startedDaysAgo(90);
        var up = service.escalate("t1", "bob");
        assertThat(up.capital()).isEqualByComparingTo("80");
        assertThat(up.steps()).hasSize(1);
        assertThat(store.audit("t1")).hasSize(2);
        assertThat(store.audit("t1").get(1).changedBy()).isEqualTo("bob");
    }

    @Test
    void stepsAreConfirmedOneByOneAndTheNextOneNeedsItsOwnTime() {
        createWithTwoSteps();
        startedDaysAgo(100);
        service.escalate("t1", "alice");
        assertThatThrownBy(() -> service.escalate("t1", "alice")).isInstanceOf(EscalationNotDueException.class)
                .hasMessageContaining("due after 180 days");
        startedDaysAgo(180);
        assertThat(service.escalate("t1", "alice").capital()).isEqualByComparingTo("160");
        assertThatThrownBy(() -> service.escalate("t1", "alice")).isInstanceOf(EscalationNotDueException.class)
                .hasMessageContaining("no escalation step left");
    }

    @Test
    void escalatingNeedsAnActorAndAnExistingAgent() {
        createWithTwoSteps();
        startedDaysAgo(500);
        assertThatThrownBy(() -> service.escalate("t1", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.escalate("nope", "alice")).isInstanceOf(AgentNotFoundException.class);
        assertThatThrownBy(() -> service.escalate(null, "alice")).isInstanceOf(AgentNotFoundException.class);
        assertThat(store.find("t1").orElseThrow().capital()).isEqualByComparingTo("40");
    }

    @Test
    void anAgentCanBeUpdatedAfterAnEscalation() {
        createWithTwoSteps();
        startedDaysAgo(100);
        service.escalate("t1", "alice");
        var updated = service.update("t1", new UpdateAgent(Map.of("window", new BigDecimal("50")), null, null, null), "alice");
        assertThat(updated.params()).containsEntry("window", new BigDecimal("50"));
        assertThat(updated.capital()).isEqualByComparingTo("80");
    }

    @Test
    void raisingTheCapitalByHandIsBoundedByTheJumpAndLoweringIsFree() {
        service.create(new CreateAgent("t1", "trend", Map.of(), List.of(A), new BigDecimal("40"), List.of()), "a");
        assertThatThrownBy(() -> service.update("t1", new UpdateAgent(null, null, new BigDecimal("81"), null), "a"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("more than 2 times 40");
        assertThat(service.update("t1", new UpdateAgent(null, null, new BigDecimal("80"), null), "a").capital())
                .isEqualByComparingTo("80");
        assertThat(service.update("t1", new UpdateAgent(null, null, new BigDecimal("40"), null), "a").capital())
                .isEqualByComparingTo("40");
        assertThatThrownBy(() -> service.update("t1", new UpdateAgent(null, null, new BigDecimal("1001"), null), "a"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
