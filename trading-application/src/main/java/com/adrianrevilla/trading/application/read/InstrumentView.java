package com.adrianrevilla.trading.application.read;

/** Read model of a catalogue entry for the API and the screen (ADR-0034). {@code brokerId} is null while unchecked. */
public record InstrumentView(String isin, String exchange, String currency, String type, String name, String sector,
                             String dataTicker, Long brokerId, boolean active, boolean tradable) {
}
