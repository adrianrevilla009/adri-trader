package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.out.InstrumentStore;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

/** Test double of the catalogue: a map plus one audit row per save that changes something, like the real one. */
final class InMemoryInstrumentStore implements InstrumentStore {
    private final TreeMap<String, Instrument> instruments = new TreeMap<>();
    private final List<InstrumentAuditEntry> audit = new ArrayList<>();
    private int saves;

    @Override
    public synchronized void save(Instrument instrument, String changedBy) {
        saves++;
        Instrument old = instruments.put(instrument.isin().value(), instrument);
        if (old == null) {
            audit.add(new InstrumentAuditEntry(instrument.isin().value(), changedBy, "created", null,
                    instrument.name()));
        } else if (!old.equals(instrument)) {
            audit.add(new InstrumentAuditEntry(instrument.isin().value(), changedBy, "changed", old.toString(),
                    instrument.toString()));
        }
    }

    @Override
    public synchronized Optional<Instrument> find(Isin isin) {
        return Optional.ofNullable(instruments.get(isin.value()));
    }

    @Override
    public synchronized List<Instrument> findAll() {
        return List.copyOf(instruments.values());
    }

    @Override
    public synchronized List<InstrumentAuditEntry> audit(Isin isin) {
        return audit.stream().filter(e -> e.isin().equals(isin.value())).toList();
    }

    /** Test helper: how many times save was called, changed or not. */
    synchronized int saves() {
        return saves;
    }
}
