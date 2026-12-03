package com.adrianrevilla.trading.data.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.BarRepository;
import com.adrianrevilla.trading.data.domain.DataQualityValidator;
import com.adrianrevilla.trading.data.domain.QualityIssue;
import com.adrianrevilla.trading.data.domain.XetraCalendar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Each instrument is validated against the holidays of its own exchange (ADR-0034). */
class IngestionPerExchangeTest {
    private static final Isin ISIN = new Isin("US67066G1040");

    /** Just enough of a repository: bars in maps, issues recorded. */
    private static final class MemoryBars implements BarRepository {
        private final Map<Long, List<Bar>> raw = new HashMap<>();
        private final Map<Long, List<Bar>> clean = new HashMap<>();
        private final List<QualityIssue> issues = new ArrayList<>();

        @Override
        public long ensureInstrument(Isin isin, String exchange, String currency, String distribution) {
            return 1L;
        }

        @Override
        public Optional<Long> findInstrumentId(Isin isin, String exchange) {
            return Optional.of(1L);
        }

        @Override
        public Optional<Long> findInstrumentId(Isin isin) {
            return Optional.of(1L);
        }

        @Override
        public void upsertRaw(long instrumentId, String source, List<Bar> bars) {
            raw.put(instrumentId, List.copyOf(bars));
        }

        @Override
        public List<Bar> loadRaw(long instrumentId, String source) {
            return raw.getOrDefault(instrumentId, List.of());
        }

        @Override
        public void replaceClean(long instrumentId, List<Bar> bars) {
            clean.put(instrumentId, List.copyOf(bars));
        }

        @Override
        public List<Bar> loadClean(long instrumentId) {
            return clean.getOrDefault(instrumentId, List.of());
        }

        @Override
        public Set<LocalDate> corporateActionDates(long instrumentId) {
            return Set.of();
        }

        @Override
        public void saveIssues(long instrumentId, List<QualityIssue> found) {
            issues.addAll(found);
        }

        @Override
        public int openCriticalIssues(long instrumentId) {
            return 0;
        }

        @Override
        public List<Long> allInstrumentIds() {
            return List.of(1L);
        }

        @Override
        public String instrumentCurrency(long instrumentId) {
            return "USD";
        }
    }

    private static Bar bar(String date) {
        BigDecimal c = new BigDecimal("100");
        return new Bar(LocalDate.parse(date), c, c.add(BigDecimal.ONE), c.subtract(BigDecimal.ONE), c, 1000);
    }

    /** 22, 23 and 29 December 2025: Xetra is closed on 24, 25 and 26 December, but the US is open on 24 and 26. */
    private static final List<Bar> SERIES = List.of(bar("2025-12-22"), bar("2025-12-23"), bar("2025-12-29"));

    @Test
    void theSameBarsAreCleanForXetraAndHaveGapsForTheUs() {
        var xetra = new MemoryBars();
        var reportXetra = IngestionService.perExchange(xetra).ingest(ISIN, "XETRA", "yahoo", SERIES, List.of("yahoo"));
        assertThat(reportXetra.issues()).filteredOn(i -> i.type() == QualityIssue.Type.GAP).isEmpty();

        var us = new MemoryBars();
        var reportUs = IngestionService.perExchange(us).ingest(ISIN, "US", "yahoo", SERIES, List.of("yahoo"));
        assertThat(reportUs.issues()).filteredOn(i -> i.type() == QualityIssue.Type.GAP)
                .extracting(QualityIssue::date)
                .containsExactlyInAnyOrder(LocalDate.parse("2025-12-24"), LocalDate.parse("2025-12-26"));
        assertThat(us.issues).isNotEmpty();
    }

    @Test
    void theSingleValidatorConstructorKeepsTheOldBehaviour() {
        var repo = new MemoryBars();
        var service = new IngestionService(repo, new DataQualityValidator(new XetraCalendar()));
        var report = service.ingest(ISIN, "US", "yahoo", SERIES, List.of("yahoo"));
        // validated with Xetra whatever the exchange says
        assertThat(report.issues()).filteredOn(i -> i.type() == QualityIssue.Type.GAP).isEmpty();
        assertThat(report.cleanBars()).isEqualTo(3);
    }
}
