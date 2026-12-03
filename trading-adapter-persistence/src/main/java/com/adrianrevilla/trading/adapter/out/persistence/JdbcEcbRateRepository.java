package com.adrianrevilla.trading.adapter.out.persistence;

import com.adrianrevilla.trading.data.application.port.out.FxRateRepository;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.sql.Date;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Store of the official ECB rates (ADR-0039). Always {@code EUR} to another currency, as the ECB publishes them. A rate
 * that is already stored is not overwritten: what the tax ledger used must stay what it was.
 */
public class JdbcEcbRateRepository implements FxRateRepository {
    private final JdbcTemplate jdbc;

    public JdbcEcbRateRepository(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    public void upsert(String from, String to, List<FxRate> rates) {
        requireEuro(from);
        jdbc.batchUpdate("""
                INSERT INTO ecb_rate(ccy, rate_date, rate) VALUES (?,?,?)
                ON CONFLICT (ccy, rate_date) DO NOTHING""",
                rates, 500, (ps, r) -> {
                    ps.setString(1, to);
                    ps.setDate(2, Date.valueOf(r.date()));
                    ps.setBigDecimal(3, r.rate());
                });
    }

    @Override
    public List<FxRate> series(String from, String to) {
        requireEuro(from);
        return jdbc.query("SELECT rate_date, rate FROM ecb_rate WHERE ccy = ? ORDER BY rate_date",
                (rs, i) -> new FxRate(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2)), to);
    }

    private static void requireEuro(String from) {
        if (!from.equals("EUR")) {
            throw new IllegalArgumentException("the ECB rates are quoted per euro, not per " + from);
        }
    }
}
