package com.adrianrevilla.trading.strategies.domain;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.core.domain.MarketSnapshot;
import com.adrianrevilla.trading.core.domain.PortfolioState;
import com.adrianrevilla.trading.core.domain.Strategy;
import com.adrianrevilla.trading.core.domain.TargetPortfolio;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Breakout (Donchian channel) for volatile instruments: enter when the close beats the highest close of the previous
 * {@code entryDays} days, leave when it falls below the lowest close of the previous {@code exitDays} days (shorter, so a
 * reversal is cut quickly). It keeps no memory of its own: whether an instrument is held comes from the portfolio state.
 *
 * <p>At most {@code maxPositions} are held, each with an equal slot of {@code 1 / maxPositions}; the rest stays in cash.
 * Instruments already held keep their place while they have not hit their exit; free slots go to the new breakouts with the
 * strongest return over the entry window. Nothing here has been shown to beat the benchmark: that needs the backtest on real
 * data (README, «Pendiente en el código»).
 */
public final class BreakoutStrategy implements Strategy {
    private final String id;
    private final List<Isin> universe;
    private final int entryDays;
    private final int exitDays;
    private final int maxPositions;

    public BreakoutStrategy(String id, List<Isin> universe, int entryDays, int exitDays, int maxPositions) {
        if (entryDays < 2 || exitDays < 2 || exitDays > entryDays) {
            throw new IllegalArgumentException("entryDays must be at least 2 and not shorter than exitDays (at least 2)");
        }
        if (maxPositions < 1) {
            throw new IllegalArgumentException("maxPositions must be at least 1");
        }
        this.id = id;
        this.universe = List.copyOf(universe);
        this.entryDays = entryDays;
        this.exitDays = exitDays;
        this.maxPositions = maxPositions;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public TargetPortfolio decide(MarketSnapshot snapshot, PortfolioState state) {
        List<Isin> keep = new ArrayList<>();
        List<Candidate> entries = new ArrayList<>();
        for (Isin isin : universe) {
            List<Bar> bars = snapshot.bars(isin);
            // the channel is built from the days before today, so today's close can break it
            if (bars.size() < Math.max(entryDays, exitDays) + 1) {
                continue;
            }
            double close = Indicators.close(bars.get(bars.size() - 1));
            if (state.holds(isin)) {
                if (close >= lowestClose(bars, exitDays)) {
                    keep.add(isin);
                }
            } else if (close > highestClose(bars, entryDays)) {
                double first = Indicators.close(bars.get(bars.size() - 1 - entryDays));
                entries.add(new Candidate(isin, first > 0 ? close / first - 1 : 0));
            }
        }
        entries.sort((a, b) -> Double.compare(b.strength, a.strength));
        List<Isin> held = new ArrayList<>(keep.subList(0, Math.min(keep.size(), maxPositions)));
        for (Candidate c : entries) {
            if (held.size() >= maxPositions) {
                break;
            }
            held.add(c.isin);
        }
        BigDecimal slot = StrategySupport.weight(1.0 / maxPositions);
        Map<Isin, BigDecimal> target = new HashMap<>();
        for (Isin isin : held) {
            target.put(isin, slot);
        }
        return new TargetPortfolio(target);
    }

    /** Highest close of the {@code days} bars before the last one. */
    private static double highestClose(List<Bar> bars, int days) {
        double max = Double.NEGATIVE_INFINITY;
        for (int i = bars.size() - 1 - days; i < bars.size() - 1; i++) {
            max = Math.max(max, Indicators.close(bars.get(i)));
        }
        return max;
    }

    /** Lowest close of the {@code days} bars before the last one. */
    private static double lowestClose(List<Bar> bars, int days) {
        double min = Double.POSITIVE_INFINITY;
        for (int i = bars.size() - 1 - days; i < bars.size() - 1; i++) {
            min = Math.min(min, Indicators.close(bars.get(i)));
        }
        return min;
    }

    private record Candidate(Isin isin, double strength) {
    }
}
