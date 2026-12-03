package com.adrianrevilla.trading.application.port.out;

import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import java.util.List;
import java.util.Optional;

/**
 * Output port: the instrument catalogue (ADR-0034) with an append-only audit trail of every change. One entry per ISIN.
 */
public interface InstrumentStore {
    /** Inserts or updates the instrument; each changed field adds one audit row with the old and new value. */
    void save(Instrument instrument, String changedBy);

    Optional<Instrument> find(Isin isin);

    /** All instruments ordered by ISIN. */
    List<Instrument> findAll();

    /** Audit rows of one instrument, oldest first. */
    List<InstrumentAuditEntry> audit(Isin isin);

    /** One audited change. {@code oldValue} is null when the instrument was added. */
    record InstrumentAuditEntry(String isin, String changedBy, String field, String oldValue, String newValue) {
    }
}
