package com.adrianrevilla.trading.application.port.in;

/** Input port (use case): records, for each agent, the dividends it was entitled to (ADR-0037). */
public interface AccrueDividends {
    /** @return how many new entitlements were recorded */
    int run();
}
