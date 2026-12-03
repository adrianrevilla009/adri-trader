-- Daily exchange rates (ADR-0035): how many `to_ccy` one `from_ccy` bought on `rate_date`. Market data, so it can be
-- reloaded; prices are stored in the currency of the instrument and converted when they are read.
CREATE TABLE fx_rate (
    from_ccy  CHAR(3)        NOT NULL,
    to_ccy    CHAR(3)        NOT NULL,
    rate_date DATE           NOT NULL,
    rate      NUMERIC(20,10) NOT NULL CHECK (rate > 0),
    PRIMARY KEY (from_ccy, to_ccy, rate_date),
    CHECK (from_ccy <> to_ccy)
);
