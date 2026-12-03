package com.adrianrevilla.trading.data.application.port.out;

import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.domain.Dividend;
import java.io.IOException;
import java.util.List;

/** A provider of the cash dividends of an instrument (ADR-0037). */
public interface DividendSource {
    String name();

    /** Every dividend the provider knows, in date order. Empty when the instrument pays none. */
    List<Dividend> fetch(Isin isin) throws IOException;
}
