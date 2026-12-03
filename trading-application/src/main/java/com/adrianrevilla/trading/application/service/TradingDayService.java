package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.RunTradingDay;
import com.adrianrevilla.trading.application.port.out.ArenaJournal;
import com.adrianrevilla.trading.application.port.out.TradingDayLog;
import com.adrianrevilla.trading.arena.application.Arena;
import com.adrianrevilla.trading.arena.domain.AgentDay;
import com.adrianrevilla.trading.arena.domain.AgentStatus;
import com.adrianrevilla.trading.arena.domain.DayReport;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.Broker;
import com.adrianrevilla.trading.core.domain.InMemoryMarketSnapshot;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.core.domain.KillSwitch;
import com.adrianrevilla.trading.core.domain.PortfolioState;
import com.adrianrevilla.trading.core.domain.RiskContext;
import com.adrianrevilla.trading.core.domain.Strategy;
import com.adrianrevilla.trading.core.domain.TargetPortfolio;
import com.adrianrevilla.trading.data.application.port.out.BarRepository;
import com.adrianrevilla.trading.execution.application.ExecutionService;
import com.adrianrevilla.trading.execution.application.port.out.OrderRepository;
import com.adrianrevilla.trading.execution.domain.RealTradingGate;
import com.adrianrevilla.trading.risk.domain.RiskManager;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The daily live loop of one agent: reconcile, read data, decide, let the risk manager judge, send, record.
 * The decision is made on the close of {@code day}; orders execute at the next open. Safe to call twice for the
 * same day: the day is claimed atomically and a second call does nothing. Works against any {@link Broker}
 * (simulated, dry-run or eToro), so the whole path is tested without eToro.
 */
public class TradingDayService implements RunTradingDay {
    private static final MathContext MC = MathContext.DECIMAL128;
    private static final int LIQUIDITY_DAYS = 20;

    private final String agentId;
    private final Strategy strategy;
    private final List<Isin> universe;
    private final BarRepository bars;
    private final ExecutionService execution;
    private final OrderRepository orders;
    private final Broker broker;
    private final KillSwitch killSwitch;
    private final RiskManager risk;
    private final TradingDayLog dayLog;
    private final ArenaJournal journal;
    private final Alerter alerter;
    private final boolean real;
    private final RealTradingGate gate;
    private final java.util.function.BiPredicate<Isin, LocalDate> expectedClosed;

    public TradingDayService(String agentId, Strategy strategy, List<Isin> universe, BarRepository bars,
            ExecutionService execution, OrderRepository orders, Broker broker, KillSwitch killSwitch, RiskManager risk,
            TradingDayLog dayLog, ArenaJournal journal, Alerter alerter, boolean real, RealTradingGate gate) {
        this(agentId, strategy, universe, bars, execution, orders, broker, killSwitch, risk, dayLog, journal, alerter, real,
                gate, (isin, day) -> false);
    }

    /**
     * @param expectedClosed true when the exchange of the instrument is closed that day by its calendar (weekend or
     *     holiday): a missing bar is then a normal day off (ADR-0036), not a data problem
     */
    public TradingDayService(String agentId, Strategy strategy, List<Isin> universe, BarRepository bars,
            ExecutionService execution, OrderRepository orders, Broker broker, KillSwitch killSwitch, RiskManager risk,
            TradingDayLog dayLog, ArenaJournal journal, Alerter alerter, boolean real, RealTradingGate gate,
            java.util.function.BiPredicate<Isin, LocalDate> expectedClosed) {
        this.expectedClosed = expectedClosed;
        this.agentId = agentId;
        this.strategy = strategy;
        this.universe = List.copyOf(universe);
        this.bars = bars;
        this.execution = execution;
        this.orders = orders;
        this.broker = broker;
        this.killSwitch = killSwitch;
        this.risk = risk;
        this.dayLog = dayLog;
        this.journal = journal;
        this.alerter = alerter;
        this.real = real;
        this.gate = gate;
    }

    @Override
    public Result run(LocalDate day) {
        if (killSwitch.isActive()) {
            return Result.of(Outcome.KILL_SWITCH_ACTIVE, "kill switch active");
        }
        if (real && !gate.allows(agentId)) {
            alerter.alert(Alerter.Level.WARNING, "Agent " + agentId + " is not enabled for real trading; skipped");
            return Result.of(Outcome.NOT_ALLOWED, "real trading not enabled for this agent");
        }

        // 1) bring the store up to date with what the broker did since the last run, and compare the whole account
        //    (all agents added up: they share one account, ADR-0030)
        execution.syncOpenOrders();
        if (!execution.reconcileAll().ok() || killSwitch.isActive()) {
            return Result.of(Outcome.HALTED, "reconciliation difference or halt; trading stopped");
        }

        // 2) data: every instrument must have its bar of the day
        Map<Isin, List<Bar>> data = new LinkedHashMap<>();
        for (Isin isin : universe) {
            List<Bar> list = bars.findInstrumentId(isin).map(bars::loadClean).orElse(List.of()).stream()
                    .filter(b -> !b.date().isAfter(day)).toList();
            if (list.isEmpty() || !list.get(list.size() - 1).date().equals(day)) {
                if (expectedClosed.test(isin, day)) {
                    // a holiday of that exchange is a day off for the agent, not a failure of the data (ADR-0036)
                    alerter.alert(Alerter.Level.INFO, "Exchange of " + isin.value() + " is closed on " + day + "; agent "
                            + agentId + " does not trade today");
                } else {
                    alerter.alert(Alerter.Level.WARNING, "No data for " + isin.value() + " on " + day + "; agent "
                            + agentId + " does not trade today");
                }
                return Result.of(Outcome.NO_DATA, "missing bar for " + isin.value());
            }
            data.put(isin, list);
        }

        // 3) claim the day; from here on a crash is never retried automatically
        if (!dayLog.claim(day, agentId)) {
            if (dayLog.status(day, agentId).filter("STARTED"::equals).isPresent()) {
                alerter.alert(Alerter.Level.CRITICAL, "Agent " + agentId + " day " + day
                        + " was started and never finished; orders may have gone out. Check by hand, not retried.");
            }
            return Result.of(Outcome.ALREADY_RAN, "day already claimed");
        }
        try {
            return trade(day, data);
        } catch (Exception e) {
            dayLog.finish(day, agentId, false, e.getClass().getSimpleName() + ": " + e.getMessage());
            alerter.alert(Alerter.Level.CRITICAL, "Agent " + agentId + " failed on " + day + ": " + e.getMessage());
            return Result.of(Outcome.FAILED, e.getMessage());
        }
    }

    private Result trade(LocalDate day, Map<Isin, List<Bar>> data) throws Exception {
        Map<Isin, BigDecimal> prices = new HashMap<>();
        Map<Isin, BigDecimal> avgValue = new HashMap<>();
        data.forEach((isin, list) -> {
            prices.put(isin, list.get(list.size() - 1).close());
            BigDecimal sum = BigDecimal.ZERO;
            List<Bar> tail = list.subList(Math.max(0, list.size() - LIQUIDITY_DAYS), list.size());
            for (Bar b : tail) {
                sum = sum.add(b.close().multiply(BigDecimal.valueOf(b.volume()), MC));
            }
            avgValue.put(isin, sum.divide(BigDecimal.valueOf(tail.size()), MC));
        });

        PortfolioState state = new PortfolioState(orders.netUnits(agentId), broker.cash());
        BigDecimal equity = state.cash();
        for (var e : state.positions().entrySet()) {
            equity = equity.add(e.getValue().multiply(prices.getOrDefault(e.getKey(), BigDecimal.ZERO), MC));
        }
        Map<LocalDate, BigDecimal> history = journal.equity(agentId);
        BigDecimal peak = history.values().stream().reduce(equity, BigDecimal::max);
        BigDecimal dayStart = history.entrySet().stream().filter(e -> e.getKey().isBefore(day))
                .reduce((a, b) -> b).map(Map.Entry::getValue).orElse(equity);

        TargetPortfolio target = strategy.decide(new InMemoryMarketSnapshot(day, data), state);
        var context = new RiskContext(state, prices, avgValue, dayStart, peak, Set.of(), true);
        RiskManager.Review review = risk.review(agentId, target, context);
        if (review.shutdownAgent()) {
            alerter.alert(Alerter.Level.CRITICAL, "Agent " + agentId + " shut down by risk: " + review.shutdownReason());
        }

        int sent = 0;
        int rejected = 0;
        int unknown = 0;
        List<String> notes = new ArrayList<>();
        for (var order : review.approved()) {
            var outcome = execution.send(order);
            switch (outcome) {
                case SUBMITTED -> sent++;
                case REJECTED -> {
                    rejected++;
                    notes.add("rejected " + order.isin().value());
                }
                case UNKNOWN -> {
                    unknown++;
                    notes.add("unknown " + order.isin().value());
                }
                case BLOCKED -> notes.add("blocked " + order.isin().value());
            }
            if (outcome == ExecutionService.SendOutcome.BLOCKED) {
                break; // the kill switch came on while sending: stop, send nothing else
            }
        }
        execution.syncOpenOrders();

        AgentStatus status = review.shutdownAgent() ? AgentStatus.RETIRED : real ? AgentStatus.REAL_SMALL : AgentStatus.ARENA;
        journal.record(new DayReport(day, List.of(new AgentDay(agentId, status, equity, sent, null))));
        String detail = "sent " + sent + ", rejected " + rejected + ", unknown " + unknown
                + (notes.isEmpty() ? "" : " (" + String.join(", ", notes) + ")");
        dayLog.finish(day, agentId, true, detail);
        return new Result(Outcome.TRADED, sent, rejected, unknown, detail);
    }
}
