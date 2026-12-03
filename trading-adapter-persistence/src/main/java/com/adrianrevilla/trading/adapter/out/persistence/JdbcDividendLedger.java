package com.adrianrevilla.trading.adapter.out.persistence;

import com.adrianrevilla.trading.application.port.out.DividendAccrualStore;
import com.adrianrevilla.trading.application.port.out.DividendHoldings;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.DividendRepository;
import com.adrianrevilla.trading.data.domain.Dividend;
import com.adrianrevilla.trading.data.domain.StoredDividend;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the dividends: the events, who held the share before them, and what each agent was entitled to (ADR-0037). */
public class JdbcDividendLedger implements DividendRepository, DividendHoldings, DividendAccrualStore {
    private static final String SOURCE = "yahoo";

    private final JdbcTemplate jdbc;

    public JdbcDividendLedger(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    public int saveNew(Isin isin, List<Dividend> dividends) {
        long instrumentId = jdbc.query("SELECT id FROM instrument WHERE isin = ? ORDER BY id LIMIT 1",
                (rs, i) -> rs.getLong(1), isin.value()).stream().findFirst().orElseThrow(
                () -> new IllegalArgumentException("instrument " + isin.value() + " has no bars yet: its dividends wait"));
        int added = 0;
        for (Dividend d : dividends) {
            added += jdbc.update("""
                    INSERT INTO dividend_event(instrument_id, ex_date, amount_per_share, source) VALUES (?,?,?,?)
                    ON CONFLICT (instrument_id, ex_date) DO NOTHING""",
                    instrumentId, Date.valueOf(d.exDate()), d.amountPerShare(), SOURCE);
        }
        return added;
    }

    @Override
    public List<StoredDividend> findBetween(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT i.isin, i.currency, e.ex_date, e.amount_per_share
                FROM dividend_event e JOIN instrument i ON i.id = e.instrument_id
                WHERE e.ex_date BETWEEN ? AND ? ORDER BY e.ex_date, i.isin""",
                (rs, n) -> new StoredDividend(new Isin(rs.getString(1).trim()), rs.getString(2).trim(),
                        rs.getDate(3).toLocalDate(), rs.getBigDecimal(4)),
                Date.valueOf(from), Date.valueOf(to));
    }

    @Override
    public Map<String, BigDecimal> unitsHeldBefore(Isin isin, LocalDate exDate) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        jdbc.query("""
                SELECT o.agent_id, SUM(CASE o.side WHEN 'BUY' THEN f.quantity ELSE -f.quantity END) AS units
                FROM fill f JOIN trade_order o ON o.id = f.order_id JOIN instrument i ON i.id = o.instrument_id
                WHERE i.isin = ? AND f.filled_at < ?
                GROUP BY o.agent_id
                HAVING SUM(CASE o.side WHEN 'BUY' THEN f.quantity ELSE -f.quantity END) > 0
                ORDER BY o.agent_id""",
                rs -> {
                    out.put(rs.getString(1), rs.getBigDecimal(2));
                }, isin.value(), Timestamp.from(exDate.atStartOfDay().toInstant(ZoneOffset.UTC)));
        return out;
    }

    @Override
    public boolean saveIfAbsent(Accrual a) {
        return jdbc.update("""
                INSERT INTO dividend_accrual(agent_id, instrument_id, ex_date, units, amount_per_share, gross_amount, currency)
                SELECT ?, i.id, ?, ?, ?, ?, ? FROM instrument i WHERE i.isin = ?
                ORDER BY i.id LIMIT 1
                ON CONFLICT (agent_id, instrument_id, ex_date) DO NOTHING""",
                a.agentId(), Date.valueOf(a.exDate()), a.units(), a.amountPerShare(), a.grossAmount(), a.currency(),
                a.isin().value()) > 0;
    }

    @Override
    public List<Accrual> findAll() {
        return jdbc.query("""
                SELECT a.agent_id, i.isin, a.ex_date, a.units, a.amount_per_share, a.gross_amount, a.currency
                FROM dividend_accrual a JOIN instrument i ON i.id = a.instrument_id
                ORDER BY a.ex_date, a.agent_id, i.isin""",
                (rs, n) -> new Accrual(rs.getString(1), new Isin(rs.getString(2).trim()), rs.getDate(3).toLocalDate(),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7).trim()));
    }
}
