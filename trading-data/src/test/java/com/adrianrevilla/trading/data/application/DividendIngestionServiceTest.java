package com.adrianrevilla.trading.data.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.DividendRepository;
import com.adrianrevilla.trading.data.domain.Dividend;
import com.adrianrevilla.trading.data.domain.StoredDividend;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DividendIngestionServiceTest {
    private static final Isin MSFT = new Isin("US5949181045");

    private static Dividend d(String day, String amount) {
        return new Dividend(LocalDate.parse(day), new BigDecimal(amount));
    }

    /** Keeps the first dividend of each day, like the real store. */
    private static final class Memory implements DividendRepository {
        final Set<LocalDate> days = new LinkedHashSet<>();
        final List<List<Dividend>> calls = new ArrayList<>();

        @Override
        public int saveNew(Isin isin, List<Dividend> dividends) {
            calls.add(dividends);
            int added = 0;
            for (Dividend x : dividends) {
                added += days.add(x.exDate()) ? 1 : 0;
            }
            return added;
        }

        @Override
        public List<StoredDividend> findBetween(LocalDate from, LocalDate to) {
            return List.of();
        }
    }

    @Test
    void storesTheDividendsAndCountsOnlyTheNewOnes() throws Exception {
        var repo = new Memory();
        var service = new DividendIngestionService(new FixedSource(List.of(d("2025-02-20", "0.83"), d("2025-05-15", "0.83"))), repo);
        assertThat(service.ingest(MSFT)).isEqualTo(2);
        assertThat(service.ingest(MSFT)).isZero(); // the same answer twice changes nothing
    }

    @Test
    void aShareWithoutDividendsIsNotAnErrorAndStoresNothing() throws Exception {
        var repo = new Memory();
        assertThat(new DividendIngestionService(new FixedSource(List.of()), repo).ingest(MSFT)).isZero();
        assertThat(repo.calls).isEmpty();
    }

    @Test
    void aSourceFailureReachesTheCaller() {
        var service = new DividendIngestionService(new FixedSource(null), new Memory());
        assertThatThrownBy(() -> service.ingest(MSFT)).isInstanceOf(IOException.class);
    }

    @Test
    void aDividendMustBePositive() {
        assertThatThrownBy(() -> d("2025-02-20", "0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> d("2025-02-20", "-1")).isInstanceOf(IllegalArgumentException.class);
    }

    private record FixedSource(List<Dividend> answer) implements com.adrianrevilla.trading.data.application.port.out.DividendSource {
        @Override
        public String name() {
            return "fixed";
        }

        @Override
        public List<Dividend> fetch(Isin isin) throws IOException {
            if (answer == null) {
                throw new IOException("offline");
            }
            return answer;
        }
    }
}
