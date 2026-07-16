-- Event definitions, moved out of Redis (event:<name>) into Postgres so the admin
-- console and event-util share one authoritative store and claimed_prizes can be an
-- atomic UPDATE instead of a synchronized read-modify-write.
--
-- Normalized (not a JSONB blob): a row per event plus a child row per currency. The
-- columns mirror EventDetails / EventDetails.CurrencyDetails field-for-field so the
-- Hibernate-generated H2 schema used by the full-context tests matches this DDL.
--
-- No data is seeded here. Existing events live in Redis and are copied over once, via
-- event-util's "Migrate events Redis->Postgres" command (see the README runbook). During
-- the transition release the app dual-writes and read-falls-back to Redis, so this table
-- starts empty and backfills without downtime.

CREATE TABLE events (
    name                     TEXT PRIMARY KEY,
    max_prizes               INTEGER,
    claimed_prizes           INTEGER,
    start_date               TIMESTAMPTZ,
    end_date                 TIMESTAMPTZ,
    prize_claim_start_date   TIMESTAMPTZ,
    prize_claim_end_date     TIMESTAMPTZ,
    timezone                 TEXT,
    custom_domain            TEXT,
    terms_and_conditions_url TEXT,
    support_url              TEXT,
    leaderboard_qr_code      BOOLEAN,
    leaderboard_refresh      INTEGER,
    public_machine_mode      BOOLEAN,
    max_level                INTEGER,
    capture_transcripts      BOOLEAN,
    transcript_exposure      TEXT,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE event_currencies (
    event_name         TEXT NOT NULL REFERENCES events(name) ON DELETE CASCADE,
    code               TEXT NOT NULL,          -- currency code, e.g. USD
    egifter_product_id TEXT,
    prize_value        INTEGER,                -- whole currency units (see CurrencyDialog)
    culture            TEXT,
    regions            TEXT,                   -- comma-joined, as the admin UI round-trips them
    PRIMARY KEY (event_name, code)
);
