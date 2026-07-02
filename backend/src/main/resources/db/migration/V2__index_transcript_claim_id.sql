-- The public transcript drill-in looks up a row by (event_name, claim_id). Index
-- it so an arbitrary/missing claimId from the public endpoint can't force a scan
-- over the indefinitely-retained transcript table. Partial: claim_id is only set
-- at proof time and is null for most rows.
CREATE INDEX idx_transcript_event_claim
    ON chat_transcript (event_name, claim_id)
    WHERE claim_id IS NOT NULL;
