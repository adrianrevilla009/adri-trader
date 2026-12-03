-- ADR-0034: the instrument table becomes the catalogue of stocks and ETFs of any market, managed from the API.
-- One listing per ISIN (agent universes name ISINs) and one ISIN per eToro id. Small table: plain constraints are fine.
ALTER TABLE instrument ADD COLUMN asset_type  VARCHAR(5)  NOT NULL DEFAULT 'ETF' CHECK (asset_type IN ('ETF', 'STOCK'));
ALTER TABLE instrument ADD COLUMN sector      VARCHAR(60) NOT NULL DEFAULT '';
ALTER TABLE instrument ADD COLUMN data_ticker VARCHAR(32) NOT NULL DEFAULT '';
ALTER TABLE instrument ADD COLUMN active      BOOLEAN     NOT NULL DEFAULT TRUE;
-- Stocks have no accumulating/distributing class.
ALTER TABLE instrument ALTER COLUMN distribution DROP NOT NULL;
-- Rows created by the ingestion before the catalogue had no name; the domain requires one.
UPDATE instrument SET name = isin WHERE name IS NULL OR name = '';
ALTER TABLE instrument ADD CONSTRAINT instrument_isin_unique UNIQUE (isin);
ALTER TABLE instrument ADD CONSTRAINT instrument_etoro_id_unique UNIQUE (etoro_id);

-- Append-only: every change of the catalogue records who, when, the old value and the new one.
CREATE TABLE instrument_audit (
    id         BIGSERIAL   PRIMARY KEY,
    isin       CHAR(12)    NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    changed_by TEXT        NOT NULL,
    field      TEXT        NOT NULL,
    old_value  TEXT,
    new_value  TEXT
);

CREATE TRIGGER instrument_audit_append_only BEFORE UPDATE OR DELETE ON instrument_audit
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();
CREATE TRIGGER instrument_audit_no_truncate BEFORE TRUNCATE ON instrument_audit
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_mutation();
