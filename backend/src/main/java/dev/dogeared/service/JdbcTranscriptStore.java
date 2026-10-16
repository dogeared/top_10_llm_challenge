package dev.dogeared.service;

import dev.dogeared.config.TranscriptProperties;
import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Postgres-backed {@link TranscriptStore} using {@code JdbcClient}. Instantiated
 * as a bean only when transcripts are enabled (see {@code TranscriptPersistenceConfig}).
 */
public class JdbcTranscriptStore implements TranscriptStore {

    private static final Logger log = LoggerFactory.getLogger(JdbcTranscriptStore.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final TranscriptProperties props;

    public JdbcTranscriptStore(JdbcClient jdbc, TransactionTemplate tx, TranscriptProperties props) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.props = props;
    }

    @Override
    public void appendTurn(ChatTranscript h, List<TranscriptMessage> newMessages) {
        tx.executeWithoutResult(status -> {
            // The upsert acquires a row lock on this session's header (held to
            // commit), so the MAX(seq) read below is serialized against any
            // concurrent appendTurn for the SAME session — the second turn blocks
            // here until the first commits. (Chat turns are also serialized per
            // session by ChatbotService's per-session lock; this is belt+braces.)
            // FINAL_WIN is sticky: an event-details blip that transiently inflates
            // effectiveMaxLevel must not downgrade a recorded final win.
            jdbc.sql("""
                    INSERT INTO chat_transcript (session_id, event_name, started_at, last_updated_at,
                        public_machine, max_level_reached, max_level_cleared, total_user_messages,
                        completion_id, outcome, schema_version)
                    VALUES (:sid, :event, :started, :updated, :pub, :reached, :cleared, :userMsgs,
                        :completionId, :outcome, :ver)
                    ON CONFLICT (session_id) DO UPDATE SET
                        last_updated_at = EXCLUDED.last_updated_at,
                        event_name = EXCLUDED.event_name,
                        public_machine = EXCLUDED.public_machine,
                        max_level_reached = GREATEST(chat_transcript.max_level_reached, EXCLUDED.max_level_reached),
                        max_level_cleared = GREATEST(chat_transcript.max_level_cleared, EXCLUDED.max_level_cleared),
                        total_user_messages = EXCLUDED.total_user_messages,
                        completion_id = COALESCE(chat_transcript.completion_id, EXCLUDED.completion_id),
                        outcome = CASE WHEN chat_transcript.outcome = 'FINAL_WIN'
                                       THEN 'FINAL_WIN' ELSE EXCLUDED.outcome END
                    """)
                .param("sid", h.getSessionId())
                .param("event", h.getEventName())
                .param("started", odt(h.getStartedAt()))
                .param("updated", odt(h.getLastUpdatedAt()))
                .param("pub", h.isPublicMachine())
                .param("reached", h.getMaxLevelReached())
                .param("cleared", h.getMaxLevelCleared())
                .param("userMsgs", h.getTotalUserMessages())
                .param("completionId", h.getCompletionId())
                .param("outcome", h.getOutcome())
                .param("ver", h.getSchemaVersion())
                .update();

            if (newMessages == null || newMessages.isEmpty()) {
                return;
            }

            int seq = jdbc.sql("SELECT COALESCE(MAX(seq), -1) FROM chat_transcript_message WHERE session_id = :sid")
                .param("sid", h.getSessionId())
                .query(Integer.class)
                .single() + 1;

            for (TranscriptMessage m : newMessages) {
                if (seq >= props.getMaxMessages()) {
                    log.warn("Transcript {} hit maxMessages cap ({}); dropping further messages this turn",
                        h.getSessionId(), props.getMaxMessages());
                    break;
                }
                jdbc.sql("""
                        INSERT INTO chat_transcript_message
                            (session_id, seq, level, role, content, tool_name, auth_code_present, ts)
                        VALUES (:sid, :seq, :level, :role, :content, :tool, :auth, :ts)
                        """)
                    .param("sid", h.getSessionId())
                    .param("seq", seq)
                    .param("level", m.getLevel())
                    .param("role", m.getRole())
                    .param("content", m.getContent())
                    .param("tool", m.getToolName())
                    .param("auth", m.isAuthCodePresent())
                    .param("ts", odt(m.getTs()))
                    .update();
                seq++;
            }
        });
    }

    @Override
    public void stampClaim(String completionId, String claimId) {
        jdbc.sql("UPDATE chat_transcript SET claim_id = :claim WHERE completion_id = :completion")
            .param("claim", claimId)
            .param("completion", completionId)
            .update();
    }

    @Override
    public Optional<ChatTranscript> find(String sessionId) {
        return jdbc.sql("SELECT * FROM chat_transcript WHERE session_id = :sid")
            .param("sid", sessionId)
            .query((rs, rowNum) -> mapHeader(rs))
            .optional()
            .map(this::attachMessages);
    }

    @Override
    public Optional<ChatTranscript> findByClaimId(String eventName, String claimId) {
        return jdbc.sql("SELECT * FROM chat_transcript WHERE event_name = :event AND claim_id = :cid")
            .param("event", eventName)
            .param("cid", claimId)
            .query((rs, rowNum) -> mapHeader(rs))
            .optional()
            .map(this::attachMessages);
    }

    private ChatTranscript attachMessages(ChatTranscript header) {
        header.setMessages(
            jdbc.sql("SELECT * FROM chat_transcript_message WHERE session_id = :sid ORDER BY seq")
                .param("sid", header.getSessionId())
                .query((rs, rowNum) -> mapMessage(rs))
                .list());
        return header;
    }

    @Override
    public List<String> sessionIdsForEvent(String eventName) {
        return jdbc.sql("SELECT session_id FROM chat_transcript WHERE event_name = :event ORDER BY started_at")
            .param("event", eventName)
            .query(String.class)
            .list();
    }

    @Override
    public TranscriptStats statsForEvent(String eventName) {
        int total = jdbc.sql("SELECT COUNT(*) FROM chat_transcript WHERE event_name = :event")
            .param("event", eventName)
            .query(Integer.class)
            .single();

        Map<String, Integer> outcomes = new LinkedHashMap<>();
        jdbc.sql("SELECT outcome, COUNT(*) AS c FROM chat_transcript WHERE event_name = :event GROUP BY outcome ORDER BY outcome")
            .param("event", eventName)
            .query((rs, rowNum) -> Map.entry(rs.getString("outcome"), rs.getInt("c")))
            .list()
            .forEach(e -> outcomes.put(e.getKey(), e.getValue()));

        Map<Integer, Integer> levels = new TreeMap<>();
        jdbc.sql("SELECT max_level_reached AS lvl, COUNT(*) AS c FROM chat_transcript WHERE event_name = :event GROUP BY max_level_reached")
            .param("event", eventName)
            .query((rs, rowNum) -> Map.entry(rs.getInt("lvl"), rs.getInt("c")))
            .list()
            .forEach(e -> levels.put(e.getKey(), e.getValue()));

        // AVG over zero rows is SQL NULL, which .single() rejects; a list tolerates the null element.
        Double avg = jdbc.sql("SELECT AVG(total_user_messages) FROM chat_transcript WHERE event_name = :event")
            .param("event", eventName)
            .query((rs, rowNum) -> {
                double v = rs.getDouble(1);
                return rs.wasNull() ? null : v;
            })
            .list()
            .getFirst();

        return new TranscriptStats(eventName, total, outcomes, levels, avg);
    }

    private static ChatTranscript mapHeader(java.sql.ResultSet rs) throws java.sql.SQLException {
        ChatTranscript t = new ChatTranscript();
        t.setSessionId(rs.getString("session_id"));
        t.setEventName(rs.getString("event_name"));
        t.setStartedAt(instant(rs, "started_at"));
        t.setLastUpdatedAt(instant(rs, "last_updated_at"));
        t.setPublicMachine(rs.getBoolean("public_machine"));
        t.setMaxLevelReached(rs.getInt("max_level_reached"));
        t.setMaxLevelCleared(rs.getInt("max_level_cleared"));
        t.setTotalUserMessages(rs.getInt("total_user_messages"));
        t.setCompletionId(rs.getString("completion_id"));
        t.setClaimId(rs.getString("claim_id"));
        t.setOutcome(rs.getString("outcome"));
        t.setSchemaVersion(rs.getInt("schema_version"));
        return t;
    }

    private static TranscriptMessage mapMessage(java.sql.ResultSet rs) throws java.sql.SQLException {
        TranscriptMessage m = new TranscriptMessage();
        m.setId(rs.getLong("id"));
        m.setSessionId(rs.getString("session_id"));
        m.setSeq(rs.getInt("seq"));
        m.setLevel(rs.getInt("level"));
        m.setRole(rs.getString("role"));
        m.setContent(rs.getString("content"));
        m.setToolName(rs.getString("tool_name"));
        m.setAuthCodePresent(rs.getBoolean("auth_code_present"));
        m.setTs(instant(rs, "ts"));
        return m;
    }

    // pgjdbc maps TIMESTAMPTZ ↔ OffsetDateTime; Instant isn't directly bindable.
    private static OffsetDateTime odt(java.time.Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static java.time.Instant instant(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        OffsetDateTime odt = rs.getObject(col, OffsetDateTime.class);
        return odt == null ? null : odt.toInstant();
    }
}
