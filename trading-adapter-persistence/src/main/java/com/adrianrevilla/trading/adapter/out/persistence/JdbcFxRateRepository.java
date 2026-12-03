package com.adrianrevilla.trading.adapter.out.persistence;

import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.sql.Date;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the exchange rate store (ADR-0035). */
public class JdbcFxRateRepository implements FxRateRepository {
    private final JdbcTemplate jdbc;

    public JdbcFxRateRepository(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    public void upsert(String from, String to, List<FxRate> rates) {
        jdbc.batchUpdate("""
                INSERT INTO fx_rate(from_ccy, to_ccy, rate_date, rate) VALUES (?,?,?,?)
                ON CONFLICT (from_ccy, to_ccy, rate_date) DO UPDATE SET rate = EXCLUDED.rate""",
                rates, 500, (ps, r) -> {
                    ps.setString(1, from);
                    ps.setString(2, to);
                    ps.setDate(3, Date.valueOf(r.date()));
                    ps.setBigDecimal(4, r.rate());
                });
    }

    @Override
    public List<FxRate> series(String from, String to) {
        return jdbc.query("""
                SELECT rate_date, rate FROM fx_rate WHERE from_ccy = ? AND to_ccy = ? ORDER BY rate_date""",
                (rs, i) -> new FxRate(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2)), from, to);
    }
}
