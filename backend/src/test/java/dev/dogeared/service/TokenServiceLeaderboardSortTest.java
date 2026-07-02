package dev.dogeared.service;

import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.KeyStorePrefix;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
