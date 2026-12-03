-- Dividends (ADR-0037). dividend_event is market data (identified from the data source); dividend_accrual is the ledger of
-- what each agent was entitled to, an ESTIMATE (gross, in the currency of the instrument). Append-only like the fills:
-- a wrong entry is corrected with a compensating one.
CREATE TABLE dividend_event (
    instrument_id    BIGINT         NOT NULL REFERENCES instrument(id),
    ex_date          DATE           NOT NULL,
    amount_per_share NUMERIC(18,8)  NOT NULL CHECK (amount_per_share > 0),
    source           VARCHAR(24)    NOT NULL,
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT now(),
    PRIMARY KEY (instrument_id, ex_date)
);

CREATE TABLE dividend_accrual (
    id               BIGSERIAL      PRIMARY KEY,
    agent_id         VARCHAR(64)    NOT NULL,
    instrument_id    BIGINT         NOT NULL REFERENCES instrument(id),
    ex_date          DATE           NOT NULL,
    units            NUMERIC(24,10) NOT NULL CHECK (units > 0),
    amount_per_share NUMERIC(18,8)  NOT NULL CHECK (amount_per_share > 0),
    gross_amount     NUMERIC(18,6)  NOT NULL CHECK (gross_amount > 0),
    currency         CHAR(3)        NOT NULL,
    status           VARCHAR(16)    NOT NULL DEFAULT 'ESTIMATE' CHECK (status IN ('ESTIMATE', 'CONFIRMED')),
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT now(),
    UNIQUE (agent_id, instrument_id, ex_date)
);

CREATE TRIGGER dividend_accrual_append_only BEFORE UPDATE OR DELETE ON dividend_accrual
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();
