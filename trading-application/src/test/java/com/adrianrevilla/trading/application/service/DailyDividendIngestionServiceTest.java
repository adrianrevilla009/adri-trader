package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.DividendIngestionService;
import com.adrianrevilla.trading.data.application.port.out.DividendRepository;
import com.adrianrevilla.trading.data.application.port.out.DividendSource;
import com.adrianrevilla.trading.data.domain.Dividend;
import com.adrianrevilla.trading.data.domain.StoredDividend;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DailyDividendIngestionServiceTest {
    private static final Isin MSFT = new Isin("US5949181045");
    private static final Isin AAPL = new Isin("US0378331005");
    private static final Isin BAD = new Isin("US88160R1014");
    private final List<String> alerts = new ArrayList<>();
    private final List<String> saved = new ArrayList<>();

    private final DividendSource source = new DividendSource() {
        @Override
        public String name() {
            return "fake";
        }

        @Override
        public List<Dividend> fetch(Isin isin) throws IOException {
            if (isin.equals(BAD)) {
                throw new IOException("offline");
            }
            return isin.equals(MSFT) ? List.of(new Dividend(LocalDate.parse("2026-11-20"), new BigDecimal("0.83")))
                    : List.of();
        }
    };
    private final DividendRepository repo = new DividendRepository() {
        @Override
        public int saveNew(Isin isin, List<Dividend> dividends) {
            saved.add(isin.value());
            return dividends.size();
        }

        @Override
        public List<StoredDividend> findBetween(LocalDate from, LocalDate to) {
            return List.of();
        }
    };

    private static Instrument stock(Isin isin) {
        return new Instrument(isin, "US", "USD", AssetType.STOCK, "x", "s", "T", null, true);
    }

    @Test
    void readsEveryInstrumentAndOneFailureDoesNotStopTheOthers() {
        Alerter alerter = (level, message) -> alerts.add(level + ":" + message);
        var job = new DailyDividendIngestionService(new DividendIngestionService(source, repo),
                () -> List.of(stock(BAD), stock(MSFT), stock(AAPL)), alerter);

        assertThat(job.run()).isEqualTo(2); // MSFT and AAPL were read; BAD failed
        assertThat(saved).containsExactly(MSFT.value());
        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0)).startsWith("WARNING:").contains(BAD.value()).contains("offline");
        assertThat(alerts.get(1)).isEqualTo("INFO:1 new dividend(s) identified");
    }

    @Test
    void saysNothingWhenThereIsNothingNew() {
        Alerter alerter = (level, message) -> alerts.add(level + ":" + message);
        var job = new DailyDividendIngestionService(new DividendIngestionService(source, repo),
                () -> List.of(stock(AAPL)), alerter);
        assertThat(job.run()).isEqualTo(1);
        assertThat(alerts).isEmpty();
    }
}
