package com.adrianrevilla.trading.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.BarRepository;
import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.domain.FxRate;
import com.adrianrevilla.trading.data.domain.QualityIssue;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConvertingBarRepositoryTest {
    private static final Isin ISIN = new Isin("IE00B4L5Y983");

    private static Bar bar(String date, String close) {
        BigDecimal c = new BigDecimal(close);
        return new Bar(LocalDate.parse(date), c, c, c, c, 100);
    }

    /** Records which method was called and gives canned answers for the ones the decorator uses. */
    private static final class Fake implements BarRepository {
        final Map<Long, List<Bar>> clean = new HashMap<>();
        final Map<Long, String> currency = new HashMap<>();
        final List<String> calls = new ArrayList<>();

        @Override
        public long ensureInstrument(Isin isin, String exchange, String ccy, String distribution) {
            calls.add("ensure:" + isin.value() + exchange + ccy + distribution);
            return 7L;
        }

        @Override
        public Optional<Long> findInstrumentId(Isin isin, String exchange) {
            calls.add("find2:" + exchange);
            return Optional.of(8L);
        }

        @Override
        public Optional<Long> findInstrumentId(Isin isin) {
            calls.add("find1");
            return Optional.of(9L);
        }

        @Override
        public void upsertRaw(long id, String source, List<Bar> bars) {
            calls.add("upsertRaw:" + id + source);
        }

        @Override
        public List<Bar> loadRaw(long id, String source) {
            calls.add("loadRaw:" + id + source);
            return List.of(bar("2025-01-02", "1"));
        }

        @Override
        public void replaceClean(long id, List<Bar> bars) {
            calls.add("replaceClean:" + id);
        }

        @Override
        public List<Bar> loadClean(long id) {
            return clean.getOrDefault(id, List.of());
        }

        @Override
        public Set<LocalDate> corporateActionDates(long id) {
            calls.add("actions:" + id);
            return Set.of(LocalDate.parse("2025-01-03"));
        }

        @Override
        public void saveIssues(long id, List<QualityIssue> issues) {
            calls.add("issues:" + id);
        }

        @Override
        public int openCriticalIssues(long id) {
            calls.add("critical:" + id);
            return 3;
        }

        @Override
        public List<Long> allInstrumentIds() {
            calls.add("all");
            return List.of(1L, 2L);
        }

        @Override
        public String instrumentCurrency(long id) {
            return currency.get(id);
        }
    }

    private static FxRateRepository rates(Map<String, List<FxRate>> series) {
        return (FxRateRepository) Proxy.newProxyInstance(FxRateRepository.class.getClassLoader(),
                new Class<?>[] {FxRateRepository.class}, (p, m, a) -> {
                    if (m.getName().equals("series")) {
                        return series.getOrDefault(a[0] + "/" + a[1], List.of());
                    }
                    throw new AssertionError("unexpected " + m.getName());
                });
    }

    @Test
    void convertsTheCleanSeriesOfAnInstrumentInAnotherCurrencyOnly() {
        var fake = new Fake();
        fake.clean.put(1L, List.of(bar("2025-01-02", "10"), bar("2025-01-03", "20")));
        fake.clean.put(2L, List.of(bar("2025-01-02", "10")));
        fake.currency.put(1L, "EUR");
        fake.currency.put(2L, "USD");
        var repo = new ConvertingBarRepository(fake,
                rates(Map.of("EUR/USD", List.of(new FxRate(LocalDate.parse("2025-01-02"), new BigDecimal("1.05")),
                        new FxRate(LocalDate.parse("2025-01-03"), new BigDecimal("1.10"))))), "USD");

        assertThat(repo.loadClean(1L)).extracting(b -> b.close().stripTrailingZeros().toPlainString())
                .containsExactly("10.5", "22");
        assertThat(repo.loadClean(2L)).isEqualTo(fake.clean.get(2L)); // already in the base currency
        assertThat(repo.loadClean(3L)).isEmpty(); // no bars: the currency is not even asked for
    }

    @Test
    void withoutRatesAnInstrumentHasNoPricesInsteadOfWrongOnes() {
        var fake = new Fake();
        fake.clean.put(1L, List.of(bar("2025-01-02", "10")));
        fake.currency.put(1L, "DKK");
        var repo = new ConvertingBarRepository(fake, rates(Map.of()), "USD");

        assertThat(repo.loadClean(1L)).isEmpty();
    }

    @Test
    void everythingElseGoesStraightToTheRealRepository() {
        var fake = new Fake();
        fake.currency.put(1L, "USD");
        var repo = new ConvertingBarRepository(fake, rates(Map.of()), "USD");

        assertThat(repo.ensureInstrument(ISIN, "US", "USD", "ACC")).isEqualTo(7L);
        assertThat(repo.findInstrumentId(ISIN, "US")).contains(8L);
        assertThat(repo.findInstrumentId(ISIN)).contains(9L);
        repo.upsertRaw(1L, "yahoo", List.of());
        assertThat(repo.loadRaw(1L, "yahoo")).hasSize(1);
        repo.replaceClean(1L, List.of());
        assertThat(repo.corporateActionDates(1L)).containsExactly(LocalDate.parse("2025-01-03"));
        repo.saveIssues(1L, List.of());
        assertThat(repo.openCriticalIssues(1L)).isEqualTo(3);
        assertThat(repo.allInstrumentIds()).containsExactly(1L, 2L);
        assertThat(repo.instrumentCurrency(1L)).isEqualTo("USD");
        assertThat(fake.calls).containsExactly("ensure:IE00B4L5Y983USUSDACC", "find2:US", "find1", "upsertRaw:1yahoo",
                "loadRaw:1yahoo", "replaceClean:1", "actions:1", "issues:1", "critical:1", "all");
    }

    @Test
    void needsItsCollaborators() {
        var fake = new Fake();
        assertThatThrownBy(() -> new ConvertingBarRepository(null, rates(Map.of()), "USD"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ConvertingBarRepository(fake, null, "USD"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ConvertingBarRepository(fake, rates(Map.of()), null))
                .isInstanceOf(NullPointerException.class);
    }
}
