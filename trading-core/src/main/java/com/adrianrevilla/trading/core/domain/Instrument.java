package com.adrianrevilla.trading.core.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One entry of the instrument catalogue (ADR-0034): a stock or an ETF of any market. It is identified by its ISIN; the
 * exchange and the currency say where and in what it is quoted. The ticker is what the market data source (Yahoo) calls
 * it and {@code brokerId} what eToro calls it (eToro does not return the ISIN, so the link is kept here).
 * Only an active instrument with a broker id can be traded; one without it can still feed data and backtests.
 * Java: a record with validation in the constructor; the "with" methods return a changed copy.
 *
 * @param exchange where it is quoted, upper case, e.g. XETRA, US, EURONEXT
 * @param currency ISO 4217 code of the quote currency, e.g. EUR, USD
 * @param sector free text to group the catalogue (sector or theme); may be empty
 * @param dataTicker the symbol of the market data source (Yahoo), e.g. NVDA, ASML.AS, EUNL.DE; empty when unknown
 * @param brokerId eToro instrument id; null while it has not been checked in the eToro catalogue
 */
public record Instrument(Isin isin, String exchange, String currency, AssetType type, String name, String sector,
                         String dataTicker, Long brokerId, boolean active) {
    private static final Pattern EXCHANGE = Pattern.compile("[A-Z][A-Z0-9_]{1,15}");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    private static final Pattern TICKER = Pattern.compile("[A-Za-z0-9.^=_-]{1,32}");
    private static final int MAX_NAME = 200;
    private static final int MAX_SECTOR = 60;

    public Instrument {
        Objects.requireNonNull(isin, "isin");
        if (exchange == null || !EXCHANGE.matcher(exchange).matches()) {
            throw new IllegalArgumentException("exchange must be 2-16 upper case letters, digits or '_': " + exchange);
        }
        if (currency == null || !CURRENCY.matcher(currency).matches()) {
            throw new IllegalArgumentException("currency must be an ISO code of 3 upper case letters: " + currency);
        }
        Objects.requireNonNull(type, "type");
        name = name == null ? "" : name.strip();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw new IllegalArgumentException("name is required, at most " + MAX_NAME + " characters");
        }
        sector = sector == null ? "" : sector.strip();
        if (sector.length() > MAX_SECTOR) {
            throw new IllegalArgumentException("sector has at most " + MAX_SECTOR + " characters");
        }
        dataTicker = dataTicker == null ? "" : dataTicker.strip();
        if (!dataTicker.isEmpty() && !TICKER.matcher(dataTicker).matches()) {
            throw new IllegalArgumentException("data ticker has 1-32 letters, digits or . ^ = _ -: " + dataTicker);
        }
        if (brokerId != null && brokerId <= 0) {
            throw new IllegalArgumentException("broker id must be positive: " + brokerId);
        }
    }

    /** It can be in the universe of an agent that sends orders: active and with a broker id. */
    public boolean tradable() {
        return active && brokerId != null;
    }

    /** It has a symbol for the market data source, so its bars can be downloaded. */
    public boolean hasDataTicker() {
        return !dataTicker.isEmpty();
    }

    public Instrument withBrokerId(Long id) {
        return new Instrument(isin, exchange, currency, type, name, sector, dataTicker, id, active);
    }

    public Instrument withActive(boolean value) {
        return new Instrument(isin, exchange, currency, type, name, sector, dataTicker, brokerId, value);
    }
}
