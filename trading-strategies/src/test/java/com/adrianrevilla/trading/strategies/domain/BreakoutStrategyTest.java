package com.adrianrevilla.trading.strategies.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.InMemoryMarketSnapshot;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.core.domain.PortfolioState;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BreakoutStrategyTest {
    private static final Isin A = new Isin("US67066G1040");
    private static final Isin B = new Isin("US0079031078");
    private static final Isin C = new Isin("US5949181045");

    /** One bar per weekday starting on a Monday; the closes are given in order. */
    private static List<Bar> bars(double... closes) {
        List<Bar> out = new ArrayList<>();
        LocalDate d = LocalDate.parse("2020-01-06");
        for (double c : closes) {
            while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) {
                d = d.plusDays(1);
            }
            BigDecimal p = BigDecimal.valueOf(c);
            out.add(new Bar(d, p, p, p, p, 1000));
            d = d.plusDays(1);
        }
        return out;
    }

    private static InMemoryMarketSnapshot snap(Map<Isin, List<Bar>> data) {
        List<Bar> any = data.values().iterator().next();
        return new InMemoryMarketSnapshot(any.get(any.size() - 1).date(), data);
    }

    private static PortfolioState flat() {
        return new PortfolioState(Map.of(), new BigDecimal("100"));
    }

    private static PortfolioState holding(Isin... isins) {
        Map<Isin, BigDecimal> units = new LinkedHashMap<>();
        for (Isin i : isins) {
            units.put(i, BigDecimal.ONE);
        }
        return new PortfolioState(units, BigDecimal.ZERO);
    }

    @Test
    void buysWhenTheCloseBeatsTheHighestCloseOfThePreviousDays() {
        var s = new BreakoutStrategy("b", List.of(A), 5, 3, 1);
        // previous five closes peak at 12; today 13 breaks it
        assertThat(s.decide(snap(Map.of(A, bars(10, 11, 12, 11, 10, 13))), flat()).weights().get(A))
                .isEqualByComparingTo("1");
        // today 12 only equals the high: no breakout
        assertThat(s.decide(snap(Map.of(A, bars(10, 11, 12, 11, 10, 12))), flat()).weights()).isEmpty();
    }

    @Test
    void theChannelIgnoresTodayAndLooksOnlyAtTheDaysBefore() {
        var s = new BreakoutStrategy("b", List.of(A), 3, 2, 1);
        // the high before today is 11 (the 50 is older than three days); 12 breaks it
        assertThat(s.decide(snap(Map.of(A, bars(50, 10, 11, 10, 12))), flat()).weights()).containsKey(A);
        // the 50 is inside the window now: 12 does not break it
        assertThat(s.decide(snap(Map.of(A, bars(10, 50, 11, 10, 12))), flat()).weights()).isEmpty();
    }

    @Test
    void doesNothingWithoutEnoughHistory() {
        var s = new BreakoutStrategy("b", List.of(A), 5, 3, 1);
        assertThat(s.decide(snap(Map.of(A, bars(10, 11, 12, 13, 14))), flat()).weights()).isEmpty();
        assertThat(s.decide(snap(Map.of(A, bars(10, 11, 12, 13, 14, 15))), flat()).weights()).containsKey(A);
    }

    @Test
    void aHolderStaysUntilTheCloseFallsBelowTheShorterLow() {
        var s = new BreakoutStrategy("b", List.of(A), 5, 3, 1);
        // the lowest close of the previous three days is 11
        assertThat(s.decide(snap(Map.of(A, bars(10, 12, 13, 12, 11, 12, 11))), holding(A)).weights()).containsKey(A);
        // 10.9 is below it: out
        assertThat(s.decide(snap(Map.of(A, bars(10, 12, 13, 12, 11, 12, 10.9))), holding(A)).weights()).isEmpty();
        // a holder is not re-bought by a breakout rule: it only needs to stay above the exit level
        assertThat(s.decide(snap(Map.of(A, bars(10, 11, 12, 11, 10, 11.5))), holding(A)).weights()).containsKey(A);
    }

    @Test
    void fillsFreeSlotsWithTheStrongestBreakoutsAndKeepsHoldersFirst() {
        var strong = bars(10, 10, 10, 10, 10, 20); // +100 % over the window
        var weak = bars(10, 10, 10, 10, 10, 11);   // +10 %
        var held = bars(10, 11, 12, 11, 12, 12);   // inside its channel: stays
        var s = new BreakoutStrategy("b", List.of(A, B, C), 5, 3, 2);
        var w = s.decide(snap(Map.of(A, weak, B, strong, C, held)), holding(C)).weights();
        assertThat(w).containsOnlyKeys(C, B);
        assertThat(w.get(B)).isEqualByComparingTo("0.5");
        assertThat(w.get(C)).isEqualByComparingTo("0.5");
    }

    @Test
    void neverHoldsMoreThanTheMaximumEvenIfMoreHoldersStayIn() {
        var up = bars(10, 11, 12, 13, 14, 15, 16);
        var s = new BreakoutStrategy("b", List.of(A, B, C), 5, 3, 2);
        var w = s.decide(snap(Map.of(A, up, B, up, C, up)), holding(A, B, C)).weights();
        assertThat(w).hasSize(2);
        assertThat(w.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isLessThanOrEqualTo(BigDecimal.ONE);
    }

    @Test
    void rejectsInvalidParameters() {
        assertThatThrownBy(() -> new BreakoutStrategy("b", List.of(A), 1, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BreakoutStrategy("b", List.of(A), 5, 6, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BreakoutStrategy("b", List.of(A), 5, 3, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theCatalogEntryCapsTheExitAtTheEntryAndTheSlotsAtTheUniverse() {
        var def = BuiltinStrategies.all().stream().filter(d -> d.id().equals("breakout")).findFirst().orElseThrow();
        var strategy = def.create("x", List.of(A), Map.of("entryDays", new BigDecimal("5"), "exitDays", new BigDecimal("9"),
                "maxPositions", new BigDecimal("4")));
        // exit capped to 5, one instrument only: a breakout takes the whole portfolio
        assertThat(strategy.decide(snap(Map.of(A, bars(10, 11, 12, 11, 10, 13))), flat()).weights().get(A))
                .isEqualByComparingTo("1");
    }
}
