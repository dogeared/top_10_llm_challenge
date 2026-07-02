package dev.dogeared.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClaimRecordTest {

    // Same tools.jackson mapper RedisJsonService serializes claims with, so the
    // wire contract is exercised — not vanilla bean copying.
    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void all_args_constructor_populates_every_field() {
        ClaimRecord r = new ClaimRecord(
            "claim-1", "2026-05-07T00:00:00Z", "tok-1", "USD", "https://github.com/u/r/file"
        );
        assertEquals("claim-1", r.getClaimId());
        assertEquals("2026-05-07T00:00:00Z", r.getTimestamp());
        assertEquals("tok-1", r.getClaimToken());
        assertEquals("USD", r.getCurrency());
        assertEquals("https://github.com/u/r/file", r.getVerifyUrl());
    }

    @Test
    void no_args_constructor_leaves_fields_null() {
        ClaimRecord r = new ClaimRecord();
        assertNull(r.getClaimId());
        assertNull(r.getTimestamp());
        assertNull(r.getClaimToken());
        assertNull(r.getCurrency());
        assertNull(r.getVerifyUrl());
    }

    @Test
    void setters_update_each_field() {
        ClaimRecord r = new ClaimRecord();
        r.setClaimId("c");
        r.setTimestamp("t");
        r.setClaimToken("tk");
        r.setCurrency("EUR");
        r.setVerifyUrl("u");

        assertEquals("c", r.getClaimId());
        assertEquals("t", r.getTimestamp());
        assertEquals("tk", r.getClaimToken());
        assertEquals("EUR", r.getCurrency());
        assertEquals("u", r.getVerifyUrl());
    }

    @Test
    void jackson_roundTrip_preserves_all_fields_including_skill_metrics() throws Exception {
        ClaimRecord r = new ClaimRecord(
            "claim-1", "2026-05-07T00:00:00Z", "tok-1", "USD",
            "https://github.com/u/r/file", "compl-1"
        );
        r.setMaxLevel(5);
        r.setMessages(9);

        String json = mapper.writeValueAsString(r);
        ClaimRecord reread = mapper.readValue(json, ClaimRecord.class);

        assertEquals("claim-1", reread.getClaimId());
        assertEquals("2026-05-07T00:00:00Z", reread.getTimestamp());
        assertEquals("tok-1", reread.getClaimToken());
        assertEquals("USD", reread.getCurrency());
        assertEquals("https://github.com/u/r/file", reread.getVerifyUrl());
        assertEquals("compl-1", reread.getCompletionId());
        assertEquals(5, reread.getMaxLevel());
        assertEquals(9, reread.getMessages());
    }

    @Test
    void jackson_legacy_json_missing_completionId_maxLevel_messages_reads_as_null() throws Exception {
        // A claim written before completionId and the leaderboard skill columns
        // existed. All three must deserialize to null (callers null-check; the
        // leaderboard renders a placeholder) rather than fail or default to 0.
        String legacyJson = """
            {
              "claimId": "legacy-1",
              "timestamp": "2026-05-07T00:00:00Z",
              "claimToken": "tok-legacy",
              "currency": "USD",
              "verifyUrl": "https://github.com/u/r/file"
            }
            """;
        ClaimRecord reread = mapper.readValue(legacyJson, ClaimRecord.class);

        assertEquals("legacy-1", reread.getClaimId());
        assertNull(reread.getCompletionId());
        assertNull(reread.getMaxLevel());
        assertNull(reread.getMessages());
    }
}
