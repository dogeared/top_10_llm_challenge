package dev.dogeared.service;

import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.CompletionMeta;
import dev.dogeared.model.KeyStorePrefix;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises TokenService.getClaimsByPattern against a real (Testcontainers)
 * Redis so the leaderboard comparator is verified end-to-end through Jackson
 * serialization. Each test seeds under a unique event name so its SCAN pattern
 * only matches its own rows — the container is shared and not flushed between
 * tests.
 */
@SpringBootTest
@ActiveProfiles("test")
class TokenServiceLeaderboardSortTest {

    @Autowired
    private TokenService tokenService;

    @Autowired
    private RedisJsonService redisJsonService;

    private ClaimRecord claim(String id, Integer maxLevel, Integer messages, String timestamp) {
        ClaimRecord r = new ClaimRecord(id, timestamp, "tok-" + id, "USD", "https://example.com/" + id);
        r.setMaxLevel(maxLevel);
        r.setMessages(messages);
        return r;
    }

    private void seed(String event, ClaimRecord record) {
        redisJsonService.set(KeyStorePrefix.CLAIM + ":" + event + ":" + record.getClaimId(), record);
    }

    private List<String> claimIds(List<ClaimRecord> records) {
        return records.stream().map(ClaimRecord::getClaimId).toList();
    }

    @Test
    void ranks_by_level_then_messages_then_timestamp_with_nulls_and_malformed_last() {
        String event = "sort-" + UUID.randomUUID();
        String pattern = KeyStorePrefix.CLAIM + ":" + event + ":*";

        // Seeded deliberately out of the expected order.
        seed(event, claim("G", null, 1, "2026-01-01T00:00:00Z")); // no level -> level 0 -> last overall
        seed(event, claim("F", 3, null, "2026-01-01T00:00:00Z")); // null messages -> last within level 3
        seed(event, claim("E", 3, 5, "2026-01-01T00:00:00Z"));    // more messages than the msg=2 cluster
        seed(event, claim("D", 3, 2, "not-a-timestamp"));         // malformed ts -> last within the L3/2 tie
        seed(event, claim("C", 3, 2, "2026-03-01T00:00:00Z"));    // later valid ts
        seed(event, claim("B", 3, 2, "2026-01-01T00:00:00Z"));    // earliest valid ts
        seed(event, claim("A", 5, 3, "2026-01-01T00:00:00Z"));    // highest level -> first

        List<ClaimRecord> ranked = tokenService.getClaimsByPattern(pattern, 100);

        // level desc; within L3 messages asc (2 < 5 < null); within L3/msg=2
        // timestamp asc with the malformed row LAST; the level-less row last of all.
        assertEquals(List.of("A", "B", "C", "D", "E", "F", "G"), claimIds(ranked));

        // Pin the intended malformed-timestamp behavior explicitly: D (unparseable
        // timestamp) must land AFTER both valid-timestamp rows in its tie. With the
        // pre-fix mapping to Instant.MIN it would have sorted FIRST ("D","B","C").
        List<String> ids = claimIds(ranked);
        assertTrue(ids.indexOf("D") > ids.indexOf("B"), "malformed timestamp must not sort before a valid one");
        assertTrue(ids.indexOf("D") > ids.indexOf("C"), "malformed timestamp must not sort before a valid one");
    }

    @Test
    void blank_timestamp_also_sorts_last_within_its_tie() {
        String event = "sort-" + UUID.randomUUID();
        String pattern = KeyStorePrefix.CLAIM + ":" + event + ":*";

        seed(event, claim("blank", 2, 4, "   "));                  // blank ts -> last within the L2/4 tie
        seed(event, claim("valid", 2, 4, "2026-01-01T00:00:00Z")); // valid ts -> first within the tie

        List<ClaimRecord> ranked = tokenService.getClaimsByPattern(pattern, 100);

        assertEquals(List.of("valid", "blank"), claimIds(ranked));
    }

    @Test
    void respects_the_limit() {
        String event = "sort-" + UUID.randomUUID();
        String pattern = KeyStorePrefix.CLAIM + ":" + event + ":*";

        seed(event, claim("A", 5, 3, "2026-01-01T00:00:00Z"));
        seed(event, claim("B", 3, 2, "2026-01-01T00:00:00Z"));
        seed(event, claim("C", 3, 2, "2026-03-01T00:00:00Z"));
        seed(event, claim("D", 1, 1, "2026-01-01T00:00:00Z"));

        List<ClaimRecord> ranked = tokenService.getClaimsByPattern(pattern, 2);

        assertEquals(2, ranked.size());
        assertEquals(List.of("A", "B"), claimIds(ranked));
    }

    /**
     * Closes the one gap the mocked tests leave: the meta write (chatbot side,
     * {@code storeCompletionMeta}) and the meta read (proof side,
     * {@code getCompletionMeta}) round-trip through the SAME real Redis + Jackson
     * under the SAME completionId, and the copied values survive all the way to
     * the leaderboard. This is the exact link the live booth relies on — a
     * player's level/messages reaching the projector after they finish.
     */
    @Test
    void completionMeta_written_by_chatbot_is_readable_at_proof_and_reaches_the_leaderboard() {
        String event = "meta-" + UUID.randomUUID();
        String pattern = KeyStorePrefix.CLAIM + ":" + event + ":*";
        String completionId = "cmp-" + UUID.randomUUID();

        // Chatbot side: a level-3 clear in 7 messages.
        tokenService.storeCompletionMeta(completionId, 3, 7);

        // Proof side: read it back by the SAME completionId it was keyed under.
        CompletionMeta meta = tokenService.getCompletionMeta(completionId);
        assertNotNull(meta, "meta stored on level clear must be readable at proof time");
        assertEquals(3, meta.getMaxLevel());
        assertEquals(7, meta.getMessages());

        // Proof copies the meta onto the ClaimRecord; the leaderboard reads it.
        seed(event, claim("meta-row", meta.getMaxLevel(), meta.getMessages(), "2026-07-02T18:00:00Z"));
        List<ClaimRecord> ranked = tokenService.getClaimsByPattern(pattern, 100);
        assertEquals(1, ranked.size());
        assertEquals(3, ranked.getFirst().getMaxLevel(), "level must survive to the leaderboard");
        assertEquals(7, ranked.getFirst().getMessages(), "messages must survive to the leaderboard");
    }

    @Test
    void getCompletionMeta_returns_null_for_a_completion_that_recorded_none() {
        // OWASP-ordering wins and pre-feature completions never wrote meta; the
        // read must be null (so the leaderboard shows its em-dash placeholder),
        // never a bogus zero.
        assertNull(tokenService.getCompletionMeta("cmp-absent-" + UUID.randomUUID()));
    }
}
