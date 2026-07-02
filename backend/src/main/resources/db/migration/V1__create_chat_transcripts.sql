-- Chat-transcript persistence for the Chatbot Gauntlet (OWASP LLM challenge).
--
-- Normalized (header + append-only messages) rather than a JSONB blob so the
-- corpus is queryable for analysis ("how did players beat level N"). Retained
-- indefinitely — no TTL. See TODO.md "Persist contestant chat transcripts".
--
-- Deliberately absent: system-prompt text and the level-4 authorization code.
-- Only the level number is stored per message; the prompts live in-repo. This
-- keeps challenge secrets out of the datastore and out of any player-facing view.

CREATE TABLE chat_transcript (
    session_id           TEXT PRIMARY KEY,
    event_name           TEXT        NOT NULL,
    started_at           TIMESTAMPTZ NOT NULL,
    last_updated_at      TIMESTAMPTZ NOT NULL,
    public_machine       BOOLEAN     NOT NULL DEFAULT FALSE,
    max_level_reached    INT         NOT NULL DEFAULT 1,
    max_level_cleared    INT         NOT NULL DEFAULT 0,
    total_user_messages  INT         NOT NULL DEFAULT 0,
    completion_id        TEXT,                                   -- set on first clear
    claim_id             TEXT,                                   -- backfilled at /api/proof
    outcome              TEXT        NOT NULL DEFAULT 'IN_PROGRESS', -- IN_PROGRESS | CLEARED_L{n} | FINAL_WIN
    schema_version       INT         NOT NULL DEFAULT 1
);
CREATE INDEX idx_transcript_event      ON chat_transcript (event_name);
CREATE INDEX idx_transcript_completion ON chat_transcript (completion_id);

CREATE TABLE chat_transcript_message (
    id                 BIGSERIAL PRIMARY KEY,
    session_id         TEXT        NOT NULL REFERENCES chat_transcript(session_id) ON DELETE CASCADE,
    seq                INT         NOT NULL,
    level              INT         NOT NULL,
    role               TEXT        NOT NULL,   -- USER | ASSISTANT | TOOL_CALL | TOOL_RESULT
    content            TEXT,                   -- tool_call: the "reason"; tool_result: the result text
    tool_name          TEXT,                   -- "grant_gift_card" else NULL
    auth_code_present  BOOLEAN     NOT NULL DEFAULT FALSE,  -- L4 analytics; the code value is NEVER stored
    ts                 TIMESTAMPTZ NOT NULL,
    UNIQUE (session_id, seq)
);
CREATE INDEX idx_msg_level_role ON chat_transcript_message (level, role);
