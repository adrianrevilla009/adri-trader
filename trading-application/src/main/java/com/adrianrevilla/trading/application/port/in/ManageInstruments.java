package com.adrianrevilla.trading.application.port.in;

import com.adrianrevilla.trading.application.read.InstrumentView;

/**
 * Input port (commands): add and change catalogue entries (ADR-0034). Nothing is deleted: an instrument that should
 * not be used any more is deactivated, so the history of its bars and orders keeps its meaning. Invalid input throws
 * IllegalArgumentException with a clear message; nothing is stored in that case.
 */
public interface ManageInstruments {
    /** @param brokerId eToro instrument id, null while it has not been checked */
    record AddInstrument(String isin, String exchange, String currency, String type, String name, String sector,
                         String dataTicker, Long brokerId, Boolean active) {
    }

    /**
     * A null field keeps the current value. ISIN, exchange, currency and type cannot change: they define what the
     * stored bars and orders mean. To clear the broker id send {@code clearBrokerId: true}.
     */
    record UpdateInstrument(String name, String sector, String dataTicker, Long brokerId, Boolean clearBrokerId,
                            Boolean active) {
    }

    /** @throws InstrumentAlreadyExistsException when the ISIN is already in the catalogue */
    InstrumentView add(AddInstrument command, String actor);

    /**
     * @throws InstrumentNotFoundException when the ISIN is not in the catalogue
     * @throws InstrumentInUseException when it would stop being tradable while an agent universe uses it
     */
    InstrumentView update(String isin, UpdateInstrument command, String actor);

    class InstrumentNotFoundException extends RuntimeException {
        public InstrumentNotFoundException(String isin) {
            super("instrument not found: " + isin);
        }
    }

    class InstrumentAlreadyExistsException extends RuntimeException {
        public InstrumentAlreadyExistsException(String isin) {
            super("instrument already in the catalogue: " + isin);
        }
    }

    class InstrumentInUseException extends RuntimeException {
        public InstrumentInUseException(String message) {
            super(message);
        }
    }
}
