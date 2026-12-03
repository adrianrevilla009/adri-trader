package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.application.port.out.DividendAccrualStore;
import com.adrianrevilla.trading.application.port.out.DividendAccrualStore.Accrual;
import com.adrianrevilla.trading.application.port.out.DividendHoldings;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.DividendRepository;
import com.adrianrevilla.trading.data.domain.Dividend;
import com.adrianrevilla.trading.data.domain.StoredDividend;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DividendAccrualServiceTest {
    private static final Isin MSFT = new Isin("US5949181045");
    private static final Clock NOW = Clock.fixed(Instant.parse("2026-12-03T22:30:00Z"), ZoneOffset.UTC);

    private final List<StoredDividend> events = new ArrayList<>();
    private final Map<String, BigDecimal> held = new LinkedHashMap<>();
    private final List<LocalDate[]> windows = new ArrayList<>();
    private final List<Accrual> saved = new ArrayList<>();
    private final List<String> alerts = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();

    private final DividendRepository repo = new DividendRepository() {
        @Override
        public int saveNew(Isin isin, List<Dividend> dividends) {
            return 0;
        }

        @Override
        public List<StoredDividend> findBetween(LocalDate from, LocalDate to) {
            windows.add(new LocalDate[] {from, to});
            return events;
        }
    };
    private final DividendHoldings holdings = (isin, exDate) -> {
        asked.add(isin.value() + "@" + exDate);
        return held;
    };
    private final DividendAccrualStore store = new DividendAccrualStore() {
        @Override
        public boolean saveIfAbsent(Accrual a) {
            boolean exists = saved.stream().anyMatch(x -> x.agentId().equals(a.agentId()) && x.isin().equals(a.isin())
                    && x.exDate().equals(a.exDate()));
            if (!exists) {
                saved.add(a);
            }
            return !exists;
        }

        @Override
        public List<Accrual> findAll() {
            return saved;
        }
    };
    private final Alerter alerter = (level, message) -> alerts.add(level + ":" + message);

    private DividendAccrualService service() {
        return new DividendAccrualService(repo, holdings, store, alerter, NOW, 45);
    }

    private static StoredDividend dividend(String exDate, String perShare) {
        return new StoredDividend(MSFT, "USD", LocalDate.parse(exDate), new BigDecimal(perShare));
    }

    @Test
    void recordsWhatEachAgentHeldTimesTheAmountPerShareAndAsksForTheLastWindow() {
        events.add(dividend("2026-11-20", "0.83"));
        held.put("a", new BigDecimal("2.5"));
        held.put("b", new BigDecimal("0.4"));

        assertThat(service().run()).isEqualTo(2);

        assertThat(windows).hasSize(1);
        assertThat(windows.get(0)[0]).isEqualTo(LocalDate.parse("2026-10-19")); // 45 days before 2026-12-03
        assertThat(windows.get(0)[1]).isEqualTo(LocalDate.parse("2026-12-03"));
        assertThat(asked).containsExactly("US5949181045@2026-11-20");
        assertThat(saved).extracting(Accrual::agentId, a -> a.grossAmount().toPlainString(), Accrual::currency)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("a", "2.075000", "USD"),
                        org.assertj.core.groups.Tuple.tuple("b", "0.332000", "USD"));
        assertThat(saved.get(0).units()).isEqualByComparingTo("2.5");
        assertThat(saved.get(0).amountPerShare()).isEqualByComparingTo("0.83");
        assertThat(alerts).hasSize(2).allSatisfy(a -> assertThat(a).startsWith("INFO:").contains("estimate"));
    }

    @Test
    void runningItAgainRecordsNothingNew() {
        events.add(dividend("2026-11-20", "0.83"));
        held.put("a", BigDecimal.ONE);
        assertThat(service().run()).isEqualTo(1);
        assertThat(service().run()).isZero();
        assertThat(saved).hasSize(1);
        assertThat(alerts).hasSize(1);
    }

    @Test
    void nobodyHoldingTheShareMeansNothingToRecord() {
        events.add(dividend("2026-11-20", "0.83"));
        assertThat(service().run()).isZero();
        assertThat(saved).isEmpty();
        assertThat(alerts).isEmpty();
    }

    @Test
    void aZeroOrNegativeHoldingAndAnAmountThatRoundsToNothingAreSkipped() {
        events.add(dividend("2026-11-20", "0.0000001"));
        held.put("a", new BigDecimal("0.5"));
        held.put("b", BigDecimal.ZERO);
        held.put("c", new BigDecimal("-1"));
        assertThat(service().run()).isZero();
    }

    @Test
    void severalDividendsEachGetTheirOwnEntitlement() {
        events.add(dividend("2026-10-30", "0.83"));
        events.add(dividend("2026-11-27", "0.90"));
        held.put("a", new BigDecimal("2"));
        assertThat(service().run()).isEqualTo(2);
        assertThat(saved).extracting(a -> a.exDate().toString()).containsExactly("2026-10-30", "2026-11-27");
    }

    @Test
    void theWindowMustBePositive() {
        assertThatThrownBy(() -> new DividendAccrualService(repo, holdings, store, alerter, NOW, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
