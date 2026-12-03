package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.data.application.FxIngestionService;
import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.application.port.out.FxSource;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DailyEcbRatesServiceTest {
    private final List<String> stored = new ArrayList<>();
    private final List<String> alerts = new ArrayList<>();

    private final FxRateRepository repo = new FxRateRepository() {
        @Override
        public void upsert(String from, String to, List<FxRate> rates) {
            stored.add(from + "/" + to + ":" + rates.size());
        }

        @Override
        public List<FxRate> series(String from, String to) {
            return List.of();
        }
    };

    private DailyEcbRatesService service(FxSource source) {
        Alerter alerter = (level, message) -> alerts.add(level + " " + message);
        return new DailyEcbRatesService(new FxIngestionService(source, repo), () -> Set.of("EUR", "USD", "DKK"), alerter);
    }

    @Test
    void loadsEveryCurrencyExceptTheEuro() {
        FxSource source = new FxSource() {
            public String name() { return "t"; }
            public List<FxRate> fetch(String from, String to) {
                return List.of(new FxRate(LocalDate.parse("2026-06-05"), BigDecimal.ONE));
            }
        };

        assertThat(service(source).run()).isEqualTo(2);
        assertThat(stored).containsExactly("EUR/DKK:1", "EUR/USD:1");
    }

    @Test
    void aFailureIsAWarningAndTheOthersStillLoad() {
        FxSource source = new FxSource() {
            public String name() { return "t"; }
            public List<FxRate> fetch(String from, String to) throws IOException {
                if (to.equals("DKK")) {
                    throw new IOException("down");
                }
                return List.of(new FxRate(LocalDate.parse("2026-06-05"), BigDecimal.ONE));
            }
        };

        assertThat(service(source).run()).isEqualTo(1);
        assertThat(alerts).singleElement().asString().startsWith("WARNING").contains("DKK");
    }
}
