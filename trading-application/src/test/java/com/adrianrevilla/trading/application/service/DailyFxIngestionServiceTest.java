package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.data.application.FxIngestionService;
import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.application.port.out.FxSource;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DailyFxIngestionServiceTest {
    private final Map<String, List<FxRate>> stored = new HashMap<>();
    private final List<String> alerts = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private int failuresLeft;

    private final FxRateRepository repo = new FxRateRepository() {
        @Override
        public void upsert(String from, String to, List<FxRate> rates) {
            stored.put(from + "/" + to, rates);
        }

        @Override
        public List<FxRate> series(String from, String to) {
            return stored.getOrDefault(from + "/" + to, List.of());
        }
    };

    private final FxSource source = new FxSource() {
        @Override
        public String name() {
            return "fake";
        }

        @Override
        public List<FxRate> fetch(String from, String to) throws IOException {
            asked.add(from + "/" + to);
            if (from.equals("XXX")) {
                return List.of();
            }
            if (failuresLeft > 0) {
                failuresLeft--;
                throw new IOException("boom");
            }
            return List.of(new FxRate(LocalDate.parse("2025-01-02"), new BigDecimal("1.05")));
        }
    };

    private DailyFxIngestionService job(Set<String> currencies) {
        Alerter alerter = (level, message) -> alerts.add(level + ":" + message);
        return new DailyFxIngestionService(new FxIngestionService(source, repo), "USD", () -> currencies, alerter, 0);
    }

    @Test
    void loadsOnePairForEachCurrencyThatIsNotTheBaseOne() {
        assertThat(job(Set.of("USD", "EUR", "DKK")).run()).isEqualTo(2);

        assertThat(asked).containsExactly("DKK/USD", "EUR/USD");
        assertThat(stored).containsOnlyKeys("DKK/USD", "EUR/USD");
        assertThat(alerts).containsExactly("INFO:Exchange rates loaded: 2/2 pairs");
    }

    @Test
    void doesNothingAndSaysNothingWhenEverythingIsInTheBaseCurrency() {
        assertThat(job(Set.of("USD")).run()).isZero();
        assertThat(asked).isEmpty();
        assertThat(alerts).isEmpty();
    }

    @Test
    void retriesATemporaryFailure() {
        failuresLeft = 2;
        assertThat(job(Set.of("EUR")).run()).isEqualTo(1);
        assertThat(asked).hasSize(3);
        assertThat(alerts).containsExactly("INFO:Exchange rates loaded: 1/1 pairs");
    }

    @Test
    void aPairThatNeverLoadsIsACriticalAlertAndTheOthersStillLoad() {
        assertThat(job(Set.of("XXX", "EUR")).run()).isEqualTo(1);

        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0)).startsWith("CRITICAL:Exchange rates XXX/USD could not be loaded");
        assertThat(alerts.get(1)).isEqualTo("INFO:Exchange rates loaded: 1/2 pairs");
        assertThat(stored).containsOnlyKeys("EUR/USD");
    }

    @Test
    void anEmptyAnswerIsAnErrorAndTheServiceNeedsItsCollaborators() {
        assertThatThrownBy(() -> new FxIngestionService(source, repo).ingest("XXX", "USD"))
                .isInstanceOf(IOException.class).hasMessageContaining("fake gave no XXX/USD rates");
        assertThatThrownBy(() -> new FxIngestionService(null, repo)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new FxIngestionService(source, null)).isInstanceOf(NullPointerException.class);
        Alerter alerter = (l, m) -> { };
        var ingestion = new FxIngestionService(source, repo);
        assertThatThrownBy(() -> new DailyFxIngestionService(null, "USD", Set::of, alerter, 0))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DailyFxIngestionService(ingestion, null, Set::of, alerter, 0))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DailyFxIngestionService(ingestion, "USD", null, alerter, 0))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new DailyFxIngestionService(ingestion, "USD", Set::of, null, 0))
                .isInstanceOf(NullPointerException.class);
    }
}
