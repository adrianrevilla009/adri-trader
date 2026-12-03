package com.adrianrevilla.trading.application.port.in;

import com.adrianrevilla.trading.application.read.InstrumentAuditView;
import com.adrianrevilla.trading.application.read.InstrumentView;
import java.util.List;
import java.util.Optional;

/** Input port (queries, CQRS level 1): reads of the instrument catalogue that never change anything (ADR-0034). */
public interface QueryInstruments {
    /** The whole catalogue ordered by ISIN. */
    List<InstrumentView> catalogue();

    Optional<InstrumentView> findInstrument(String isin);

    /** Changes of one instrument, oldest first. @throws ManageInstruments.InstrumentNotFoundException if unknown */
    List<InstrumentAuditView> instrumentAudit(String isin);
}
