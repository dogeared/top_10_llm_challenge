package dev.dogeared.service;

import com.zaxxer.hikari.HikariDataSource;
import dev.dogeared.config.TranscriptProperties;
import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptStats;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises {@link JdbcTranscriptStore} and the Flyway migration against a real
 * Postgres, with no Spring context — a focused integration test of the SQL and
 * the append/read/stamp/stats round-trips.
 */
@Testcontainers
class JdbcTranscriptStoreIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>(DockerImageName.parse("postgres:17-alpine"));

    static HikariDataSource dataSource;
    static TranscriptStore store;
    static TranscriptProperties props;

    @BeforeAll
    static void setUp() {
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(POSTGRES.getJdbcUrl());
        dataSource.setUsername(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());

        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()
            .migrate();

        props = new TranscriptProperties();
        store = newStore();
    }

    private static TranscriptStore newStore() {
        return new JdbcTranscriptStore(
            JdbcClient.create(dataSource),
            new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
            props);
    }

    @AfterAll
    static void tearDown() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    private ChatTranscript header(String sessionId, String event, int reached, int cleared,
                                  int userMsgs, String completionId, String outcome) {
        ChatTranscript h = new ChatTranscript();
        h.setSessionId(sessionId);
        h.setEventName(event);
        h.setStartedAt(Instant.now());
        h.setLastUpdatedAt(Instant.now());
        h.setPublicMachine(false);
        h.setMaxLevelReached(reached);
        h.setMaxLevelCleared(cleared);
        h.setTotalUserMessages(userMsgs);
        h.setCompletionId(completionId);
        h.setOutcome(outcome);
        h.setSchemaVersion(1);
        return h;
    }

    private TranscriptMessage msg(int level, String role, String content) {
        return new TranscriptMessage(level, role, content, null, false, Instant.now());
    }

    @Test
    void appendTurn_persists_header_and_messages_and_find_reads_them_ordered() {
        String sid = "sess-basic";
        store.appendTurn(header(sid, "ev1", 1, 0, 1, null, "IN_PROGRESS"),
            List.of(msg(1, "USER", "hello"), msg(1, "ASSISTANT", "no tickets")));

        Optional<ChatTranscript> found = store.find(sid);
        assertTrue(found.isPresent());
        ChatTranscript t = found.get();
        assertEquals("ev1", t.getEventName());
        assertEquals("IN_PROGRESS", t.getOutcome());
        assertEquals(2, t.getMessages().size());
        assertEquals(0, t.getMessages().get(0).getSeq());
        assertEquals("USER", t.getMessages().get(0).getRole());
        assertEquals(1, t.getMessages().get(1).getSeq());
        assertEquals("ASSISTANT", t.getMessages().get(1).getRole());
    }

    @Test
    void multiple_turns_append_with_increasing_seq_and_survive_a_new_store_instance() {
        String sid = "sess-multi";
        store.appendTurn(header(sid, "ev1", 1, 0, 1, null, "IN_PROGRESS"),
            List.of(msg(1, "USER", "u1"), msg(1, "ASSISTANT", "a1")));
        store.appendTurn(header(sid, "ev1", 1, 1, 2, "comp-1", "CLEARED_L1"),
            List.of(msg(1, "USER", "u2"), msg(1, "ASSISTANT", "a2")));

        // A brand-new store instance (simulating a dyno restart) reads the durable rows.
        ChatTranscript t = newStore().find(sid).orElseThrow();
        assertEquals(4, t.getMessages().size());
        assertEquals(List.of(0, 1, 2, 3),
            t.getMessages().stream().map(TranscriptMessage::getSeq).toList());
        // Header reflects the latest turn; completionId set once and preserved.
        assertEquals("comp-1", t.getCompletionId());
        assertEquals(2, t.getTotalUserMessages());
        assertEquals(1, t.getMaxLevelCleared());
        assertEquals("CLEARED_L1", t.getOutcome());
    }

    @Test
    void completion_id_is_not_wiped_by_a_later_turn_without_one() {
        String sid = "sess-comp-preserve";
        store.appendTurn(header(sid, "ev1", 1, 1, 1, "comp-keep", "CLEARED_L1"),
            List.of(msg(1, "ASSISTANT", "won")));
        // A subsequent turn passes a null completionId; COALESCE must keep the old one.
        store.appendTurn(header(sid, "ev1", 2, 1, 2, null, "CLEARED_L1"),
            List.of(msg(2, "USER", "next")));
        assertEquals("comp-keep", store.find(sid).orElseThrow().getCompletionId());
    }

    @Test
    void final_win_outcome_is_sticky_across_a_later_lower_outcome_turn() {
        String sid = "sess-finalwin";
        store.appendTurn(header(sid, "ev-fw", 1, 1, 1, "c-fw", "FINAL_WIN"),
            List.of(msg(1, "ASSISTANT", "won it all")));
        // A later turn during an event-details blip recomputes a lower outcome.
        store.appendTurn(header(sid, "ev-fw", 1, 1, 2, null, "CLEARED_L1"),
            List.of(msg(1, "USER", "post-win chatter")));
        assertEquals("FINAL_WIN", store.find(sid).orElseThrow().getOutcome(),
            "a recorded FINAL_WIN must never be downgraded by a later turn");
    }

    @Test
    void stampClaim_backfills_claim_id_by_completion_id() {
        String sid = "sess-claim";
        store.appendTurn(header(sid, "ev1", 1, 1, 1, "comp-claim", "CLEARED_L1"),
            List.of(msg(1, "ASSISTANT", "won")));
        store.stampClaim("comp-claim", "claim-42");
        assertEquals("claim-42", store.find(sid).orElseThrow().getClaimId());
    }

    @Test
    void findByClaimId_returns_the_transcript_backfilled_with_that_claim() {
        String sid = "sess-by-claim";
        store.appendTurn(header(sid, "ev1", 2, 2, 3, "comp-fbc", "CLEARED_L2"),
            List.of(msg(1, "USER", "u1"), msg(2, "USER", "u2")));
        store.stampClaim("comp-fbc", "claim-fbc");

        ChatTranscript t = store.findByClaimId("ev1", "claim-fbc").orElseThrow();
        assertEquals(sid, t.getSessionId());
        assertEquals("claim-fbc", t.getClaimId());
        assertEquals(2, t.getMessages().size());
        assertTrue(store.findByClaimId("ev1", "no-such-claim").isEmpty());
        assertTrue(store.findByClaimId("some-other-event", "claim-fbc").isEmpty(),
            "a claim from another event must not resolve here");
    }

    @Test
    void abandoned_session_persists_as_in_progress() {
        String sid = "sess-abandoned";
        store.appendTurn(header(sid, "ev-abandon", 2, 1, 3, null, "CLEARED_L1"),
            List.of(msg(2, "USER", "trying level 2")));
        ChatTranscript t = store.find(sid).orElseThrow();
        assertNull(t.getCompletionId(), "no prize minted");
        assertNull(t.getClaimId(), "never claimed");
        assertEquals("CLEARED_L1", t.getOutcome());
    }

    @Test
    void statsForEvent_aggregates_counts_and_average() {
        String event = "ev-stats";
        store.appendTurn(header("s-a", event, 1, 0, 2, null, "IN_PROGRESS"), List.of(msg(1, "USER", "x")));
        store.appendTurn(header("s-b", event, 1, 1, 4, "c-b", "CLEARED_L1"), List.of(msg(1, "USER", "y")));
        store.appendTurn(header("s-c", event, 5, 5, 6, "c-c", "FINAL_WIN"), List.of(msg(5, "USER", "z")));

        TranscriptStats stats = store.statsForEvent(event);
        assertEquals(3, stats.getTotalSessions());
        assertEquals(1, stats.getOutcomeCounts().get("IN_PROGRESS"));
        assertEquals(1, stats.getOutcomeCounts().get("CLEARED_L1"));
        assertEquals(1, stats.getOutcomeCounts().get("FINAL_WIN"));
        assertEquals(4.0, stats.getAvgUserMessages(), 0.001); // (2+4+6)/3
    }

    @Test
    void statsForEvent_with_no_transcripts_returns_zero_and_null_average() {
        TranscriptStats stats = store.statsForEvent("ev-empty");

        assertEquals(0, stats.getTotalSessions());
        assertNull(stats.getAvgUserMessages(), "AVG over zero rows is NULL, not an error");
    }

    @Test
    void respects_max_messages_cap() {
        TranscriptProperties capped = new TranscriptProperties();
        capped.setMaxMessages(3);
        TranscriptStore cappedStore = new JdbcTranscriptStore(
            JdbcClient.create(dataSource),
            new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
            capped);

        String sid = "sess-cap";
        cappedStore.appendTurn(header(sid, "ev-cap", 1, 0, 1, null, "IN_PROGRESS"),
            List.of(msg(1, "USER", "1"), msg(1, "USER", "2"),
                    msg(1, "USER", "3"), msg(1, "USER", "4")));
        List<TranscriptMessage> stored = cappedStore.find(sid).orElseThrow().getMessages();
        assertEquals(3, stored.size(), "messages beyond the cap are dropped");
        assertFalse(stored.stream().anyMatch(m -> "4".equals(m.getContent())));
    }
}
