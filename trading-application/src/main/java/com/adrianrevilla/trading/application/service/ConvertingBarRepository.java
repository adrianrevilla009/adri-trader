package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.BarRepository;
import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.domain.CurrencyConverter;
import com.adrianrevilla.trading.data.domain.FxRate;
import com.adrianrevilla.trading.data.domain.QualityIssue;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A {@link BarRepository} whose clean series come out in the base currency of the bot (ADR-0035). Prices are stored in the
 * currency of each instrument and converted when read, so the strategies, the risk rules and the valuation all see one
 * currency, and a USD investor feels the exchange rate of a EUR stock as the real thing it is. Everything that is not a
 * read of the clean series goes straight to the real repository.
 */
public class ConvertingBarRepository implements BarRepository {
    private static final Logger LOG = LoggerFactory.getLogger(ConvertingBarRepository.class);

    private final BarRepository delegate;
    private final FxRateRepository rates;
    private final String baseCurrency;

    public ConvertingBarRepository(BarRepository delegate, FxRateRepository rates, String baseCurrency) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.rates = Objects.requireNonNull(rates, "rates");
        this.baseCurrency = Objects.requireNonNull(baseCurrency, "baseCurrency");
    }

    @Override
    public List<Bar> loadClean(long instrumentId) {
        List<Bar> bars = delegate.loadClean(instrumentId);
        if (bars.isEmpty()) {
            return bars;
        }
        String currency = delegate.instrumentCurrency(instrumentId);
        if (currency.equals(baseCurrency)) {
            return bars;
        }
        List<FxRate> series = rates.series(currency, baseCurrency);
        List<Bar> converted = CurrencyConverter.convert(bars, series);
        if (converted.size() < bars.size()) {
            LOG.warn("Instrument {} ({}): {} of {} bars have no {}/{} rate and were left out", instrumentId, currency,
                    bars.size() - converted.size(), bars.size(), currency, baseCurrency);
        }
        return converted;
    }

    // ---- everything else: unchanged ----

    @Override
    public long ensureInstrument(Isin isin, String exchange, String currency, String distribution) {
        return delegate.ensureInstrument(isin, exchange, currency, distribution);
    }

    @Override
    public Optional<Long> findInstrumentId(Isin isin, String exchange) {
        return delegate.findInstrumentId(isin, exchange);
    }

    @Override
    public Optional<Long> findInstrumentId(Isin isin) {
        return delegate.findInstrumentId(isin);
    }

    @Override
    public void upsertRaw(long instrumentId, String source, List<Bar> bars) {
        delegate.upsertRaw(instrumentId, source, bars);
    }

    @Override
    public List<Bar> loadRaw(long instrumentId, String source) {
        return delegate.loadRaw(instrumentId, source);
    }

    @Override
    public void replaceClean(long instrumentId, List<Bar> bars) {
        delegate.replaceClean(instrumentId, bars);
    }

    @Override
    public Set<LocalDate> corporateActionDates(long instrumentId) {
        return delegate.corporateActionDates(instrumentId);
    }

    @Override
    public void saveIssues(long instrumentId, List<QualityIssue> issues) {
        delegate.saveIssues(instrumentId, issues);
    }

    @Override
    public int openCriticalIssues(long instrumentId) {
        return delegate.openCriticalIssues(instrumentId);
    }

    @Override
    public List<Long> allInstrumentIds() {
        return delegate.allInstrumentIds();
    }

    @Override
    public String instrumentCurrency(long instrumentId) {
        return delegate.instrumentCurrency(instrumentId);
    }
}
