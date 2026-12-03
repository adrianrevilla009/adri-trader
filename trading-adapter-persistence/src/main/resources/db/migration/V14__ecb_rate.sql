-- Official ECB reference rates (ADR-0039): how many units of a currency one euro buys on each day the ECB published.
-- Apart from fx_rate (Yahoo, to value positions): this one is what the tax ledger converts with. Never overwritten.
CREATE TABLE ecb_rate (
    ccy       CHAR(3)        NOT NULL CHECK (ccy <> 'EUR'),
    rate_date DATE           NOT NULL,
    rate      NUMERIC(20,10) NOT NULL CHECK (rate > 0),
    source    VARCHAR(16)    NOT NULL DEFAULT 'ecb',
    PRIMARY KEY (ccy, rate_date)
);
