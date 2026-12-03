package com.adrianrevilla.trading.strategies.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.InMemoryMarketSnapshot;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.core.domain.PortfolioState;
import com.adrianrevilla.trading.core.domain.TargetPortfolio;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Exact values and edges of the strategies and their indicators (mutation testing showed the older tests let many
 * comparisons and formulas change unnoticed). Every number here is computed by hand in the comment next to it.
 */
class StrategyBoundaryTest {
    private static final Isin A = new Isin("IE00B4L5Y983");
    private static final Isin B = new Isin("IE00B5BMR087");
    private static final Isin C = new Isin("IE00BK5BQT80");
    private static final LocalDate END = LocalDate.parse("2020-03-04"); // a Wednesday

    /** Bars on consecutive weekdays, the last one on {@code end}; closes are given oldest first. */
    private static List<Bar> bars(LocalDate end, double... closes) {
        List<Bar> out = new ArrayList<>();
        LocalDate d = end;
        for (int i = closes.length - 1; i >= 0; ) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                BigDecimal p = BigDecimal.valueOf(closes[i]);
                out.add(new Bar(d, p, p, p, p, 1));
                i--;
            }
            d = d.minusDays(1);
        }
        Collections.reverse(out);
        return out;
    }

    private static List<Bar> bars(double... closes) {
        return bars(END, closes);
    }

    private static InMemoryMarketSnapshot snap(Map<Isin, List<Bar>> s) {
        LocalDate asOf = s.values().stream().map(b -> b.get(b.size() - 1).date()).max(LocalDate::compareTo).orElseThrow();
        return new InMemoryMarketSnapshot(asOf, s);
    }

    private static PortfolioState flat() {
        return new PortfolioState(Map.of(), new BigDecimal("100"));
    }

    private static double[] upThenTwoDrops() { // 100..119, then 118, 117
        double[] c = new double[22];
        for (int i = 0; i < 20; i++) {
            c[i] = 100 + i;
        }
        c[20] = 118;
        c[21] = 117;
        return c;
    }

    private static double[] rising() { // 100..121
        double[] c = new double[22];
        for (int i = 0; i < 22; i++) {
            c[i] = 100 + i;
        }
        return c;
    }

    private static double[] falling() { // 121..100
        double[] c = new double[22];
        for (int i = 0; i < 22; i++) {
            c[i] = 121 - i;
        }
        return c;
    }

    // ---- indicators

    @Test
    void smaNeedsExactlyTheWindowAndAveragesTheLastBars() {
        var b = bars(10, 20, 30);
        assertThat(Indicators.sma(b, 3).getAsDouble()).isEqualTo(20.0); // (10+20+30)/3
        assertThat(Indicators.sma(b, 2).getAsDouble()).isEqualTo(25.0); // only the last two
        assertThat(Indicators.sma(b, 4)).isEmpty();
    }

    @Test
    void returnOverNeedsOneMoreBarThanDaysAndUsesFirstAndLast() {
        var b = bars(10, 20, 30);
        assertThat(Indicators.returnOver(b, 2).getAsDouble()).isEqualTo(2.0); // 30/10 - 1
        assertThat(Indicators.returnOver(b, 1).getAsDouble()).isEqualTo(0.5); // 30/20 - 1
        assertThat(Indicators.returnOver(b, 3)).isEmpty(); // 3 bars, 3 days: no start bar
        assertThat(Indicators.returnOver(b, 4)).isEmpty();
    }

    @Test
    void volatilityIsTheSampleStandardDeviationOfTheLastReturns() {
        // returns 0.1, 0.1, 0 -> mean 1/15, sum of squares 1/150, sample variance 1/300
        var b = bars(100, 110, 121, 121);
        assertThat(Indicators.volatility(b, 3).getAsDouble()).isCloseTo(Math.sqrt(1.0 / 300), within(1e-9));
        // only the last two returns (0.1, 0): mean 0.05, sample variance 0.005
        assertThat(Indicators.volatility(b, 2).getAsDouble()).isCloseTo(Math.sqrt(0.005), within(1e-9));
        assertThat(Indicators.volatility(bars(100, 110, 121), 3)).isEmpty(); // needs window + 1 bars
        assertThat(Indicators.volatility(bars(100, 100, 100, 100), 3).getAsDouble()).isZero();
    }

    @Test
    void rsiHandlesGainsLossesAndFlatSeries() {
        assertThat(Indicators.rsi(bars(10, 11, 8), 2).getAsDouble()).isCloseTo(25.0, within(1e-9)); // gain 1, loss 3
        assertThat(Indicators.rsi(bars(10, 11, 12), 2).getAsDouble()).isEqualTo(100.0);
        assertThat(Indicators.rsi(bars(12, 11, 10), 2).getAsDouble()).isZero();
        assertThat(Indicators.rsi(bars(10, 10, 10), 2).getAsDouble()).isEqualTo(50.0);
        assertThat(Indicators.rsi(bars(10, 11), 2)).isEmpty(); // needs period + 1 bars
        assertThat(Indicators.rsi(bars(9, 10, 11, 8), 2).getAsDouble()).isCloseTo(25.0, within(1e-9)); // old bars ignored
    }

    // ---- strategy support

    @Test
    void firstBarOfMonthLooksAtMonthAndYear() {
        assertThat(StrategySupport.isFirstBarOfMonth(List.of())).isFalse();
        assertThat(StrategySupport.isFirstBarOfMonth(bars(1))).isTrue(); // a single bar counts as a start
        assertThat(StrategySupport.isFirstBarOfMonth(bars(LocalDate.parse("2020-03-04"), 1, 1))).isFalse();
        assertThat(StrategySupport.isFirstBarOfMonth(bars(LocalDate.parse("2020-03-02"), 1, 1))).isTrue();
        // same month number, different year
        var jan = List.of(bar("2020-01-31", 1), bar("2021-01-04", 1));
        assertThat(StrategySupport.isFirstBarOfMonth(jan)).isTrue();
    }

    private static Bar bar(String date, double close) {
        BigDecimal p = BigDecimal.valueOf(close);
        return new Bar(LocalDate.parse(date), p, p, p, p, 1);
    }

    @Test
    void currentWeightsAreValueOverEquityRoundedDownAndSkipUnpricedPositions() {
        var snapshot = snap(Map.of(A, bars(10)));
        var state = new PortfolioState(Map.of(A, BigDecimal.ONE), new BigDecimal("20"));
        assertThat(StrategySupport.currentWeights(snapshot, state).weights().get(A)).isEqualByComparingTo("0.3333333333");

        // B has no price: it is left out and does not count in the equity
        var withUnpriced = new PortfolioState(Map.of(A, BigDecimal.ONE, B, BigDecimal.TEN), new BigDecimal("10"));
        var w = StrategySupport.currentWeights(snapshot, withUnpriced).weights();
        assertThat(w).containsOnlyKeys(A);
        assertThat(w.get(A)).isEqualByComparingTo("0.5");
    }

    @Test
    void zeroEquityMeansAllCash() {
        var snapshot = snap(Map.of(A, bars(10)));
        assertThat(StrategySupport.currentWeights(snapshot, new PortfolioState(Map.of(), BigDecimal.ZERO)).weights())
                .isEmpty();
        assertThat(StrategySupport.currentWeights(snapshot, new PortfolioState(Map.of(B, BigDecimal.TEN), BigDecimal.ZERO))
                .weights()).isEmpty();
    }

    @Test
    void weightIsRoundedDownToNineDecimals() {
        assertThat(StrategySupport.weight(1.0 / 3)).isEqualByComparingTo("0.333333333");
        assertThat(StrategySupport.weight(0.5)).isEqualByComparingTo("0.5");
    }

    // ---- swing

    private static SwingRsi swing(int window, double entry, double exit, int maxHold, int maxPos, Isin... universe) {
        return new SwingRsi("s", List.of(universe), window, entry, exit, maxHold, maxPos);
    }

    @Test
    void swingEntersAPullbackInAnUptrendOnlyBelowTheEntryRsi() {
        var s = snap(Map.of(A, bars(upThenTwoDrops())));
        assertThat(swing(10, 10, 65, 10, 1, A).decide(s, flat()).weights().get(A)).isEqualByComparingTo("1");
        // RSI is exactly 0: "below 0" is false
        assertThat(swing(10, 0, 65, 10, 1, A).decide(s, flat()).weights()).isEmpty();
        // price equal to its average (window 1) is not "above"
        assertThat(swing(1, 10, 65, 10, 1, A).decide(s, flat()).weights()).isEmpty();
        // not enough bars for the trend window, or for the RSI
        assertThat(swing(30, 10, 65, 10, 1, A).decide(s, flat()).weights()).isEmpty();
        assertThat(swing(1, 10, 65, 10, 1, A).decide(snap(Map.of(A, bars(10, 9))), flat()).weights()).isEmpty();
    }

    @Test
    void swingFillsAtMostMaxPositionsWithEqualSlots() {
        var s = snap(Map.of(A, bars(upThenTwoDrops()), B, bars(upThenTwoDrops())));
        var one = swing(10, 10, 65, 10, 1, A, B).decide(s, flat()).weights();
        assertThat(one).hasSize(1);
        assertThat(one.values().iterator().next()).isEqualByComparingTo("1");
        var two = swing(10, 10, 65, 10, 2, A, B).decide(s, flat()).weights();
        assertThat(two).containsOnlyKeys(A, B);
        assertThat(two.get(A)).isEqualByComparingTo("0.5");
    }

    private static PortfolioState holding(Isin isin, LocalDate since) {
        return new PortfolioState(Map.of(isin, BigDecimal.ONE), BigDecimal.ZERO, Map.of(isin, since));
    }

    @Test
    void swingKeepsAHolderUntilOneOfTheThreeExitsFires() {
        var drop = snap(Map.of(A, bars(upThenTwoDrops())));
        LocalDate asOf = END;
        // RSI is 0, equal to exitRsi 0: not above it; held 3 days of 10; price above the average
        assertThat(swing(10, 10, 0, 10, 1, A).decide(drop, holding(A, asOf.minusDays(3))).weights()).containsOnlyKeys(A);
        // no entry date known: counts as 0 days
        assertThat(swing(10, 10, 0, 10, 1, A).decide(drop, new PortfolioState(Map.of(A, BigDecimal.ONE), BigDecimal.ZERO))
                .weights()).containsOnlyKeys(A);
        // price equal to the average is not below it
        assertThat(swing(1, 10, 100, 10, 1, A).decide(drop, holding(A, asOf.minusDays(3))).weights())
                .containsOnlyKeys(A);
    }

    @Test
    void swingNeverKeepsMoreHoldersThanMaxPositionsEvenIfTheBrokerStillHoldsMore() {
        // a sale that did not happen (e.g. no bar that day) can leave more positions than slots: the weights must stay <= 100 %
        var s = snap(Map.of(A, bars(upThenTwoDrops()), B, bars(upThenTwoDrops())));
        var both = new PortfolioState(Map.of(A, BigDecimal.ONE, B, BigDecimal.ONE), BigDecimal.ZERO,
                Map.of(A, END.minusDays(3), B, END.minusDays(3)));
        var weights = swing(10, 10, 0, 10, 1, A, B).decide(s, both).weights();
        assertThat(weights).containsOnlyKeys(A); // the first in the universe order keeps the slot
        assertThat(weights.get(A)).isEqualByComparingTo("1");
    }

    @Test
    void swingExitsOnRsiOnTimeOrBelowTheAverageAndDoesNotReenterTheSameDay() {
        LocalDate asOf = END;
        var drop = snap(Map.of(A, bars(upThenTwoDrops())));
        // time: 10 days held of 10 -> out, although the entry rules would say "buy" (no re-entry on the same decision)
        assertThat(swing(10, 10, 100, 10, 1, A).decide(drop, holding(A, asOf.minusDays(10))).weights()).isEmpty();
        assertThat(swing(10, 10, 100, 10, 1, A).decide(drop, holding(A, asOf.minusDays(9))).weights())
                .containsOnlyKeys(A);
        // RSI above the exit level
        var up = snap(Map.of(A, bars(rising())));
        assertThat(swing(10, 10, 65, 100, 1, A).decide(up, holding(A, asOf.minusDays(1))).weights()).isEmpty();
        // price below its average
        var down = snap(Map.of(A, bars(falling())));
        assertThat(swing(10, 10, 100, 100, 1, A).decide(down, holding(A, asOf.minusDays(1))).weights()).isEmpty();
        // too little data to judge: the position is not kept
        assertThat(swing(1, 10, 65, 10, 1, A).decide(snap(Map.of(A, bars(10, 9))), holding(A, asOf.minusDays(1)))
                .weights()).isEmpty();
    }

    // ---- trend

    @Test
    void trendSendsEveryIdleSlotToTheSafeAssetAndNothingWhenNoneIsIdle() {
        var down = bars(downSeries());
        var safe = bars(constant(60, 100));
        var s = snap(Map.of(A, down, C, down, B, safe));
        var w = new TrendStrategy("t", List.of(A, C), B, 20, 0.0).decide(s, flat()).weights();
        assertThat(w).containsOnlyKeys(B);
        assertThat(w.get(B)).isEqualByComparingTo("1"); // two idle slots of 0.5

        var allIn = snap(Map.of(A, bars(upSeries()), B, safe));
        assertThat(new TrendStrategy("t", List.of(A), B, 20, 0.0).decide(allIn, flat()).weights()).containsOnlyKeys(A);

        // a safe asset without prices is not bought
        var noSafePrices = snap(Map.of(A, down));
        assertThat(new TrendStrategy("t", List.of(A), B, 20, 0.0).decide(noSafePrices, flat()).weights()).isEmpty();
    }

    @Test
    void trendWithoutABandHoldsOnEqualityButDoesNotEnterOnEquality() {
        var level = snap(Map.of(A, bars(constant(30, 100))));
        var strategy = new TrendStrategy("t", List.of(A), null, 20, 0.0);
        assertThat(strategy.decide(level, new PortfolioState(Map.of(A, BigDecimal.ONE), BigDecimal.ZERO)).weights())
                .containsOnlyKeys(A); // close >= average
        assertThat(strategy.decide(level, flat()).weights()).isEmpty(); // close > average is false
        // too short for the window: idle, with no safe asset nothing is bought
        assertThat(strategy.decide(snap(Map.of(A, bars(constant(10, 100)))), flat()).weights()).isEmpty();
    }

    private static double[] downSeries() {
        double[] c = new double[60];
        for (int i = 0; i < 60; i++) {
            c[i] = 200 - i;
        }
        return c;
    }

    private static double[] upSeries() {
        double[] c = new double[60];
        for (int i = 0; i < 60; i++) {
            c[i] = 100 + i;
        }
        return c;
    }

    private static double[] constant(int n, double v) {
        double[] c = new double[n];
        java.util.Arrays.fill(c, v);
        return c;
    }

    // ---- momentum and volatility target

    private static final LocalDate FIRST_OF_MONTH = LocalDate.parse("2020-03-02"); // after Friday 2020-02-28

    @Test
    void momentumPicksTheBestPositiveReturnsWhateverTheOrderOfTheUniverse() {
        var s = snap(Map.of(A, bars(FIRST_OF_MONTH, 100, 100, 100, 100, 110), // +10 %
                B, bars(FIRST_OF_MONTH, 100, 100, 100, 100, 130), // +30 %
                C, bars(FIRST_OF_MONTH, 100, 100, 100, 100, 100))); // 0 %: not positive
        var best = new MomentumRotation("m", List.of(A, B, C), 3, 1).decide(s, flat()).weights();
        assertThat(best).containsOnlyKeys(B);
        assertThat(best.get(B)).isEqualByComparingTo("1");
        assertThat(new MomentumRotation("m", List.of(B, A, C), 3, 1).decide(s, flat()).weights()).containsOnlyKeys(B);
        var two = new MomentumRotation("m", List.of(A, B, C), 3, 2).decide(s, flat()).weights();
        assertThat(two).containsOnlyKeys(A, B); // C has a zero return
        assertThat(two.get(A)).isEqualByComparingTo("0.5");
        var flatOnly = snap(Map.of(C, bars(FIRST_OF_MONTH, 100, 100, 100, 100, 100)));
        assertThat(new MomentumRotation("m", List.of(C), 3, 1).decide(flatOnly, flat()).weights()).isEmpty();
    }

    @Test
    void momentumAndVolatilityTargetHoldTheCurrentWeightsOutsideTheFirstBarOfTheMonth() {
        var s = snap(Map.of(A, bars(END, 100, 100, 100, 100, 110)));
        var holder = new PortfolioState(Map.of(A, BigDecimal.ONE), BigDecimal.ZERO);
        assertThat(new MomentumRotation("m", List.of(A), 3, 1).decide(s, holder).weights().get(A))
                .isEqualByComparingTo("1");
        assertThat(new VolatilityTarget("v", List.of(A), 3, 1.0).decide(s, holder).weights().get(A))
                .isEqualByComparingTo("1");
    }

    @Test
    void volatilityTargetIgnoresAZeroVolatilityInstrumentAndCapsTheRest() {
        var s = snap(Map.of(A, bars(FIRST_OF_MONTH, 100, 100, 100, 100, 100, 100),
                B, bars(FIRST_OF_MONTH, 100, 102, 100, 102, 100, 102)));
        var w = new VolatilityTarget("v", List.of(A, B), 3, 0.6).decide(s, flat()).weights();
        assertThat(w).containsOnlyKeys(B);
        assertThat(w.get(B)).isEqualByComparingTo("0.6"); // the only one would take 100 %, capped at 60 %
    }

    @Test
    void volatilityTargetWeighsByInverseVolatility() {
        var calm = bars(FIRST_OF_MONTH, 100, 101, 100, 101, 100, 101);
        var wild = bars(FIRST_OF_MONTH, 100, 110, 100, 110, 100, 110);
        var w = new VolatilityTarget("v", List.of(A, B), 3, 1.0).decide(snap(Map.of(A, calm, B, wild)), flat()).weights();
        double vc = Indicators.volatility(calm, 3).getAsDouble();
        double vw = Indicators.volatility(wild, 3).getAsDouble();
        double expectedCalm = (1 / vc) / (1 / vc + 1 / vw);
        assertThat(w.get(A).doubleValue()).isCloseTo(expectedCalm, within(1e-6));
        assertThat(w.get(A).add(w.get(B)).doubleValue()).isCloseTo(1.0, within(1e-6));
        assertThat(w.get(A)).isGreaterThan(w.get(B));
    }

    // ---- control strategy (seeded random)

    private static List<Bar> longSeries() {
        return bars(LocalDate.parse("2020-06-30"), constant(130, 100));
    }

    private static InMemoryMarketSnapshot on(LocalDate day, Map<Isin, List<Bar>> all) {
        return new InMemoryMarketSnapshot(day, all);
    }

    private static List<LocalDate> days(int n) {
        List<Bar> b = longSeries();
        return b.subList(b.size() - n, b.size()).stream().map(Bar::date).toList();
    }

    @Test
    void theControlHoldsWhatItHasWhenTheRebalanceProbabilityIsZero() {
        var all = Map.of(A, longSeries(), B, longSeries());
        var holder = new PortfolioState(Map.of(A, BigDecimal.ONE), BigDecimal.ZERO);
        var strategy = new RandomMatchedStrategy("r", List.of(A, B), 7, 0.9, 0.0, 1);
        assertThat(strategy.id()).isEqualTo("r");
        for (LocalDate d : days(40)) {
            assertThat(strategy.decide(on(d, all), holder).weights()).containsOnlyKeys(A);
        }
    }

    @Test
    void theControlAlwaysRebalancesWithProbabilityOneAndSkipsUnpricedInstruments() {
        var all = Map.of(A, longSeries(), B, longSeries()); // C has no prices
        var strategy = new RandomMatchedStrategy("r", List.of(A, B, C), 7, 0.9, 1.0, 3);
        for (LocalDate d : days(40)) {
            TargetPortfolio t = strategy.decide(on(d, all), flat());
            assertThat(t.weights()).containsOnlyKeys(A, B);
            assertThat(t.weights().get(A)).isEqualByComparingTo("0.45"); // 0.9 over the 2 priced instruments
        }
    }

    @Test
    void theControlPicksDifferentInstrumentsOnDifferentDaysAndIsReproducible() {
        var all = Map.of(A, longSeries(), B, longSeries());
        var strategy = new RandomMatchedStrategy("r", List.of(A, B), 7, 0.9, 1.0, 1);
        var seen = new TreeSet<String>();
        List<String> first = new ArrayList<>();
        for (LocalDate d : days(60)) {
            var keys = strategy.decide(on(d, all), flat()).weights().keySet();
            assertThat(keys).hasSize(1);
            seen.add(keys.iterator().next().value());
            first.add(keys.iterator().next().value());
        }
        assertThat(seen).containsExactly(A.value(), B.value());
        List<String> second = new ArrayList<>();
        for (LocalDate d : days(60)) {
            second.add(new RandomMatchedStrategy("r", List.of(A, B), 7, 0.9, 1.0, 1).decide(on(d, all), flat()).weights()
                    .keySet().iterator().next().value());
        }
        assertThat(second).isEqualTo(first);
        // another seed gives another sequence
        List<String> other = new ArrayList<>();
        for (LocalDate d : days(60)) {
            other.add(new RandomMatchedStrategy("r", List.of(A, B), 8, 0.9, 1.0, 1).decide(on(d, all), flat()).weights()
                    .keySet().iterator().next().value());
        }
        assertThat(other).isNotEqualTo(first);
    }

    @Test
    void anEmptyPortfolioOftenEntersEarlyEvenWhenTheRebalanceProbabilityIsZero() {
        var all = Map.of(A, longSeries(), B, longSeries());
        // one day, many seeds (consecutive seeds of java.util.Random give correlated first draws, far-apart ones do not)
        LocalDate day = days(1).get(0);
        long entered = java.util.stream.LongStream.range(0, 200).filter(seed -> !new RandomMatchedStrategy("r", List.of(A, B),
                seed, 0.9, 0.0, 1).decide(on(day, all), flat()).weights().isEmpty()).count();
        assertThat(entered).as("about half of 200 seeds").isBetween(60L, 140L);
    }

    @Test
    void theSeededSequenceIsPinned() {
        var all = Map.of(A, longSeries(), B, longSeries());
        var strategy = new RandomMatchedStrategy("r", List.of(A, B), 42, 0.9, 1.0, 1);
        StringBuilder sb = new StringBuilder();
        for (LocalDate d : days(20)) {
            sb.append(strategy.decide(on(d, all), flat()).weights().containsKey(A) ? 'A' : 'B');
        }
        assertThat(sb.toString()).isEqualTo("BBABAAABBAABBAABBAAB");
    }

    @Test
    void buyAndHoldHoldsEverythingWhenPricedAndStaysInCashWhenNot() {
        var strategy = new BuyAndHold("b", A);
        assertThat(strategy.decide(snap(Map.of(A, bars(10))), flat()).weights().get(A)).isEqualByComparingTo("1");
        assertThat(strategy.decide(snap(Map.of(B, bars(10))), flat()).weights()).isEmpty();
    }

    // ---- parameter specs and definitions

    @Test
    void anIntegerParamRejectsFractionsAndADecimalParamAcceptsThem() {
        var whole = ParamSpec.integer("n", "d", 5, 1, 10);
        assertThat(whole.accepts(new BigDecimal("3"))).isTrue();
        assertThat(whole.accepts(new BigDecimal("3.0"))).isTrue();
        assertThat(whole.accepts(new BigDecimal("2.5"))).isFalse();
        assertThat(whole.accepts(new BigDecimal("1"))).isTrue();
        assertThat(whole.accepts(new BigDecimal("10"))).isTrue();
        assertThat(whole.accepts(new BigDecimal("0"))).isFalse();
        assertThat(whole.accepts(new BigDecimal("11"))).isFalse();
        assertThat(whole.accepts(null)).isFalse();
        var frac = ParamSpec.decimal("x", "d", "1", "0", "10");
        assertThat(frac.accepts(new BigDecimal("2.5"))).isTrue();
        assertThat(frac.accepts(new BigDecimal("0"))).isTrue();
        assertThat(frac.accepts(new BigDecimal("10.01"))).isFalse();
        assertThatThrownBy(() -> frac.check(new BigDecimal("11"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("a number between 0 and 10");
        assertThatThrownBy(() -> whole.check(new BigDecimal("2.5"))).hasMessageContaining("a whole number");
    }

    @Test
    void theBuiltinDefinitionsHaveNamesAndDescriptions() {
        var defs = BuiltinStrategies.all().stream().collect(java.util.stream.Collectors.toMap(StrategyDefinition::id, d -> d));
        assertThat(defs.get("buy-and-hold").name()).isEqualTo("Buy and hold");
        assertThat(defs.get("trend").name()).isEqualTo("Trend following");
        assertThat(defs.get("momentum").name()).isEqualTo("Momentum rotation");
        assertThat(defs.get("vol-target").name()).isEqualTo("Volatility target");
        assertThat(defs.get("swing").name()).isEqualTo("Swing (RSI)");
        defs.values().forEach(d -> assertThat(d.description()).isNotBlank());
    }

    @Test
    void theParamsOfADefinitionReachTheStrategy() {
        var catalog = new StrategyCatalog(BuiltinStrategies.all());
        var s = snap(Map.of(A, bars(upSeries())));
        // window 20 and no band: the uptrend is bought (a window of 0 would never be)
        var noBand = catalog.create("a", "trend", List.of(A),
                Map.of("window", new BigDecimal("20"), "band", BigDecimal.ZERO));
        assertThat(noBand.decide(s, flat()).weights()).containsOnlyKeys(A);
        // a 10 % band: 159 is not 10 % above its 20-day average (149.5), so nothing is bought (a band of 0 would buy)
        var wideBand = catalog.create("a", "trend", List.of(A),
                Map.of("window", new BigDecimal("20"), "band", new BigDecimal("0.1")));
        assertThat(wideBand.decide(s, flat()).weights()).isEmpty();
    }

    @Test
    void anUnknownStrategyCannotBeCreated() {
        var catalog = new StrategyCatalog(BuiltinStrategies.all());
        assertThatThrownBy(() -> catalog.create("a", "magic", List.of(A), Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unknown strategy: magic");
    }
}
