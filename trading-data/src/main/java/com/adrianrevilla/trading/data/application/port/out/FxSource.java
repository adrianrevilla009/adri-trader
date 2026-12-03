package com.adrianrevilla.trading.data.application.port.out;

import com.adrianrevilla.trading.data.domain.FxRate;
import java.io.IOException;
import java.util.List;

/** A provider of daily exchange rates (ADR-0035). */
public interface FxSource {
    String name();

    /** The daily series of how many {@code to} one {@code from} buys, in date order. */
    List<FxRate> fetch(String from, String to) throws IOException;
}
