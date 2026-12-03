package com.adrianrevilla.trading.adapter.out.persistence;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.tax.application.port.out.TaxTradeSource;
import com.adrianrevilla.trading.tax.domain.OfficialRates;
import com.adrianrevilla.trading.tax.domain.TaxTrade;
import com.adrianrevilla.trading.tax.domain.TaxTradeConverter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** Reads the executed trades of an agent from the ledger, in chronological order, for the TaxLedger. */
public class JdbcTaxTradeSource implements TaxTradeSource {
    /** The ECB publishes nothing on weekends and holidays: a few days of staleness are normal, more is a gap. */
    private static final int MAX_STALE_DAYS = 5;

    private final JdbcTemplate jdbc;
    private final String accountCurrency;
    private final JdbcEcbRateRepository ecb;

    /** Account in euros: the amounts are already what the tax ledger needs. */
    public JdbcTaxTradeSource(DataSource dataSource) {
        this(dataSource, "EUR");
    }

    /** @param accountCurrency the currency the fills are recorded in; other than EUR they are converted with the ECB rate (ADR-0039) */
    public JdbcTaxTradeSource(DataSource dataSource, String accountCurrency) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.accountCurrency = accountCurrency;
        this.ecb = new JdbcEcbRateRepository(dataSource);
    }

    /** @throws OfficialRates.MissingOfficialRate when the account is not in euros and a trade has no official rate */
    public List<TaxTrade> trades(String agentId) {
        List<TaxTrade> raw = rawTrades(agentId);
        if (accountCurrency.equals("EUR")) {
            return raw;
        }
        Map<LocalDate, BigDecimal> series = new HashMap<>();
        ecb.series("EUR", accountCurrency).forEach(r -> series.put(r.date(), r.rate()));
        return TaxTradeConverter.toEur(raw, new OfficialRates(accountCurrency, series, MAX_STALE_DAYS));
    }

    private List<TaxTrade> rawTrades(String agentId) {
        return jdbc.query("""
                SELECT f.filled_at, i.isin, o.side, f.quantity, f.amount_eur, f.fee_eur
                FROM fill f JOIN trade_order o ON o.id = f.order_id JOIN instrument i ON i.id = o.instrument_id
                WHERE o.agent_id = ? ORDER BY f.filled_at, f.created_at, f.id""",
                (rs, n) -> new TaxTrade(
                        rs.getTimestamp(1).toInstant().atZone(ZoneOffset.UTC).toLocalDate(),
                        new Isin(rs.getString(2).trim()),
                        TaxTrade.Side.valueOf(rs.getString(3)),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)),
                agentId);
    }
}
