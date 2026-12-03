package com.adrianrevilla.trading.application.read;

/** One audited change of a catalogue entry: who changed which field, from which value to which. */
public record InstrumentAuditView(String isin, String actor, String field, String oldValue, String newValue) {
}
