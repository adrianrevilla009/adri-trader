package com.adrianrevilla.trading.application.service;

import com.adrianrevilla.trading.application.port.in.ManageInstruments;
import com.adrianrevilla.trading.application.port.in.QueryInstruments;
import com.adrianrevilla.trading.application.port.out.AgentStore;
import com.adrianrevilla.trading.application.port.out.InstrumentStore;
import com.adrianrevilla.trading.application.read.InstrumentAuditView;
import com.adrianrevilla.trading.application.read.InstrumentView;
import com.adrianrevilla.trading.core.domain.AgentConfig;
import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Use cases of the instrument catalogue (ADR-0034). The rules of one entry live in {@link Instrument}; this class adds
 * the rules that need other data: an ISIN is added once, and an instrument cannot stop being tradable while an agent
 * universe uses it (the agent would fail every day). Commands are synchronized, as in {@link AgentService}.
 */
public class InstrumentService implements ManageInstruments, QueryInstruments {
    private final InstrumentStore store;
    private final AgentStore agents;

    public InstrumentService(InstrumentStore store, AgentStore agents) {
        this.store = Objects.requireNonNull(store, "store");
        this.agents = Objects.requireNonNull(agents, "agents");
    }

    // ---- commands ----

    @Override
    public synchronized InstrumentView add(AddInstrument command, String actor) {
        requireActor(actor);
        Objects.requireNonNull(command, "command");
        Isin isin = isin(command.isin());
        if (store.find(isin).isPresent()) {
            throw new InstrumentAlreadyExistsException(isin.value());
        }
        requireFreeBrokerId(command.brokerId(), isin);
        Instrument added = new Instrument(isin, upper(command.exchange(), "exchange"),
                upper(command.currency(), "currency"), type(command.type()), command.name(), command.sector(),
                command.dataTicker(), command.brokerId(), command.active() == null || command.active());
        store.save(added, actor);
        return view(added);
    }

    @Override
    public synchronized InstrumentView update(String isin, UpdateInstrument command, String actor) {
        requireActor(actor);
        Objects.requireNonNull(command, "command");
        Instrument old = require(isin);
        if (Boolean.TRUE.equals(command.clearBrokerId()) && command.brokerId() != null) {
            throw new IllegalArgumentException("send either brokerId or clearBrokerId, not both");
        }
        Long brokerId = Boolean.TRUE.equals(command.clearBrokerId()) ? null
                : command.brokerId() != null ? command.brokerId() : old.brokerId();
        requireFreeBrokerId(brokerId, old.isin());
        Instrument updated = new Instrument(old.isin(), old.exchange(), old.currency(), old.type(),
                command.name() != null ? command.name() : old.name(),
                command.sector() != null ? command.sector() : old.sector(),
                command.dataTicker() != null ? command.dataTicker() : old.dataTicker(),
                brokerId, command.active() != null ? command.active() : old.active());
        if (old.tradable() && !updated.tradable()) {
            List<String> users = agentsUsing(old.isin());
            if (!users.isEmpty()) {
                throw new InstrumentInUseException("instrument " + old.isin().value()
                        + " is in the universe of agent(s) " + String.join(", ", users)
                        + ": take it out of those universes first");
            }
        }
        store.save(updated, actor);
        return view(updated);
    }

    /**
     * Adds the instruments that are not in the catalogue yet and fills an empty data ticker or broker id of the ones
     * that are; it never overwrites a value someone set. Idempotent: the bot calls it on every start.
     *
     * @return how many instruments were added or completed
     */
    public synchronized int seed(List<Instrument> instruments, String actor) {
        requireActor(actor);
        int changed = 0;
        for (Instrument wanted : instruments) {
            Instrument old = store.find(wanted.isin()).orElse(null);
            if (old == null) {
                store.save(brokerIdFree(wanted) ? wanted : new Instrument(wanted.isin(), wanted.exchange(),
                        wanted.currency(), wanted.type(), wanted.name(), wanted.sector(), wanted.dataTicker(), null,
                        wanted.active()), actor);
                changed++;
                continue;
            }
            Instrument filled = new Instrument(old.isin(), old.exchange(), old.currency(), old.type(), old.name(),
                    old.sector().isEmpty() ? wanted.sector() : old.sector(),
                    old.hasDataTicker() ? old.dataTicker() : wanted.dataTicker(),
                    old.brokerId() != null ? old.brokerId() : freeBrokerIdOrNull(wanted.brokerId(), old.isin()),
                    old.active());
            if (!filled.equals(old)) {
                store.save(filled, actor);
                changed++;
            }
        }
        return changed;
    }

    /** The eToro id is unique in the catalogue: a second instrument with the same one is a conflict (409), not a database error. */
    private void requireFreeBrokerId(Long brokerId, Isin isin) {
        if (brokerId != null && store.findAll().stream()
                .anyMatch(i -> brokerId.equals(i.brokerId()) && !i.isin().equals(isin))) {
            throw new InstrumentInUseException("the eToro id " + brokerId + " already belongs to another instrument");
        }
    }

    private Long freeBrokerIdOrNull(Long brokerId, Isin isin) {
        return brokerId != null && store.findAll().stream()
                .anyMatch(i -> brokerId.equals(i.brokerId()) && !i.isin().equals(isin)) ? null : brokerId;
    }

    private boolean brokerIdFree(Instrument wanted) {
        return wanted.brokerId() == null || freeBrokerIdOrNull(wanted.brokerId(), wanted.isin()) != null;
    }

    // ---- queries ----

    @Override
    public List<InstrumentView> catalogue() {
        return store.findAll().stream().map(InstrumentService::view).toList();
    }

    @Override
    public Optional<InstrumentView> findInstrument(String isin) {
        try {
            return isin == null ? Optional.empty() : store.find(new Isin(isin)).map(InstrumentService::view);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    public List<InstrumentAuditView> instrumentAudit(String isin) {
        Instrument found = require(isin);
        return store.audit(found.isin()).stream()
                .map(e -> new InstrumentAuditView(e.isin(), e.changedBy(), e.field(), e.oldValue(), e.newValue()))
                .toList();
    }

    /** ISINs an agent that sends orders may use: active and with a broker id. */
    public Set<Isin> tradable() {
        return store.findAll().stream().filter(Instrument::tradable).map(Instrument::isin).collect(Collectors.toSet());
    }

    // ---- helpers ----

    private List<String> agentsUsing(Isin isin) {
        return agents.findAll().stream().filter(a -> a.universe().contains(isin)).map(AgentConfig::id).toList();
    }

    private Instrument require(String isin) {
        Optional<Instrument> found;
        try {
            found = isin == null ? Optional.empty() : store.find(new Isin(isin));
        } catch (IllegalArgumentException e) {
            found = Optional.empty();
        }
        return found.orElseThrow(() -> new InstrumentNotFoundException(isin));
    }

    private static Isin isin(String value) {
        if (value == null) {
            throw new IllegalArgumentException("isin is required");
        }
        return new Isin(value.strip().toUpperCase(Locale.ROOT));
    }

    private static String upper(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.strip().toUpperCase(Locale.ROOT);
    }

    private static AssetType type(String value) {
        if (value == null) {
            throw new IllegalArgumentException("type is required: ETF or STOCK");
        }
        try {
            return AssetType.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("type must be ETF or STOCK, was " + value, e);
        }
    }

    private static void requireActor(String actor) {
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("the actor is required for the audit trail");
        }
    }

    static InstrumentView view(Instrument i) {
        return new InstrumentView(i.isin().value(), i.exchange(), i.currency(), i.type().name(), i.name(), i.sector(),
                i.dataTicker(), i.brokerId(), i.active(), i.tradable());
    }
}
