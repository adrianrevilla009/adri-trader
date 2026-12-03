package com.adrianrevilla.trading.adapter.out.persistence;

import com.adrianrevilla.trading.application.port.out.InstrumentStore;
import com.adrianrevilla.trading.core.application.port.out.InstrumentCatalog;
import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * JDBC adapter of the instrument catalogue (ADR-0034). It is also the {@link InstrumentCatalog} of the broker: the eToro
 * id of an ISIN is read from here, so a change from the screen is used by the next order. A save is one transaction
 * with its audit rows. Rows are rebuilt through the domain, so a row edited by hand into nonsense fails loudly.
 */
public class JdbcInstrumentStore implements InstrumentStore, InstrumentCatalog {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcInstrumentStore(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    @Override
    public void save(Instrument instrument, String changedBy) {
        Objects.requireNonNull(instrument, "instrument");
        if (changedBy == null || changedBy.isBlank()) {
            throw new IllegalArgumentException("changedBy is required for the audit trail");
        }
        tx.executeWithoutResult(status -> {
            // Lock the row so two saves of the same instrument cannot interleave their audit rows.
            jdbc.queryForList("SELECT id FROM instrument WHERE isin = ? FOR UPDATE", instrument.isin().value());
            Instrument old = find(instrument.isin()).orElse(null);
            if (old == null) {
                jdbc.update("""
                        INSERT INTO instrument (isin, exchange, currency, asset_type, name, sector, data_ticker,
                            etoro_id, active)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                        instrument.isin().value(), instrument.exchange(), instrument.currency(),
                        instrument.type().name(), instrument.name(), instrument.sector(), instrument.dataTicker(),
                        instrument.brokerId(), instrument.active());
                audit(instrument, changedBy, "created", null, describe(instrument));
                return;
            }
            if (old.equals(instrument)) {
                return;
            }
            auditChanges(old, instrument, changedBy);
            jdbc.update("""
                    UPDATE instrument SET exchange = ?, currency = ?, asset_type = ?, name = ?, sector = ?,
                        data_ticker = ?, etoro_id = ?, active = ?
                    WHERE isin = ?""", instrument.exchange(), instrument.currency(), instrument.type().name(),
                    instrument.name(), instrument.sector(), instrument.dataTicker(), instrument.brokerId(),
                    instrument.active(), instrument.isin().value());
        });
    }

    private void auditChanges(Instrument old, Instrument now, String by) {
        field(now, by, "exchange", old.exchange(), now.exchange());
        field(now, by, "currency", old.currency(), now.currency());
        field(now, by, "type", old.type().name(), now.type().name());
        field(now, by, "name", old.name(), now.name());
        field(now, by, "sector", old.sector(), now.sector());
        field(now, by, "dataTicker", old.dataTicker(), now.dataTicker());
        field(now, by, "brokerId", text(old.brokerId()), text(now.brokerId()));
        field(now, by, "active", String.valueOf(old.active()), String.valueOf(now.active()));
    }

    private void field(Instrument i, String by, String name, String oldValue, String newValue) {
        if (!Objects.equals(oldValue, newValue)) {
            audit(i, by, name, oldValue, newValue);
        }
    }

    private void audit(Instrument i, String by, String field, String oldValue, String newValue) {
        jdbc.update("""
                INSERT INTO instrument_audit (isin, changed_by, field, old_value, new_value)
                VALUES (?, ?, ?, ?, ?)""", i.isin().value(), by, field, oldValue, newValue);
    }

    private static String text(Long value) {
        return value == null ? null : value.toString();
    }

    private static String describe(Instrument i) {
        return i.type() + " " + i.exchange() + " " + i.currency() + " " + i.name();
    }

    @Override
    public Optional<Instrument> find(Isin isin) {
        return jdbc.query("""
                SELECT isin, exchange, currency, asset_type, name, sector, data_ticker, etoro_id, active
                FROM instrument WHERE isin = ?""", JdbcInstrumentStore::row, isin.value()).stream().findFirst();
    }

    @Override
    public List<Instrument> findAll() {
        return jdbc.query("""
                SELECT isin, exchange, currency, asset_type, name, sector, data_ticker, etoro_id, active
                FROM instrument ORDER BY isin""", JdbcInstrumentStore::row);
    }

    @Override
    public List<InstrumentAuditEntry> audit(Isin isin) {
        return jdbc.query("""
                        SELECT isin, changed_by, field, old_value, new_value FROM instrument_audit
                        WHERE isin = ? ORDER BY id""",
                (rs, i) -> new InstrumentAuditEntry(rs.getString(1).trim(), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5)), isin.value());
    }

    /** eToro id of an active instrument; an inactive one is not traded, so it has no id for the broker. */
    @Override
    public Optional<Long> brokerId(Isin isin) {
        return find(isin).filter(Instrument::active).map(Instrument::brokerId);
    }

    /** The ISIN behind an eToro id, active or not: a position opened before deactivating must still be recognised. */
    @Override
    public Optional<Isin> isin(long brokerId) {
        return jdbc.query("SELECT isin FROM instrument WHERE etoro_id = ?", (rs, i) -> new Isin(rs.getString(1).trim()),
                brokerId).stream().findFirst();
    }

    private static Instrument row(ResultSet rs, int i) throws SQLException {
        long etoro = rs.getLong("etoro_id");
        Long brokerId = rs.wasNull() ? null : etoro;
        return new Instrument(new Isin(rs.getString("isin").trim()), rs.getString("exchange"),
                rs.getString("currency").trim(), AssetType.valueOf(rs.getString("asset_type")), rs.getString("name"),
                rs.getString("sector"), rs.getString("data_ticker"), brokerId, rs.getBoolean("active"));
    }
}
