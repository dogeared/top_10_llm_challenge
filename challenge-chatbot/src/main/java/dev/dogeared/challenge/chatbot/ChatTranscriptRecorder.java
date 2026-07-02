package dev.dogeared.challenge.chatbot;

import dev.dogeared.config.TranscriptProperties;
import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.service.TranscriptService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Maps a chat turn's LangChain4j messages to persistable {@link TranscriptMessage}
 * rows and hands them to the backend {@link TranscriptService}. Lives in the
 * chatbot module because that's where LangChain4j is on the classpath.
 *
 * <p><b>Secret hygiene (load-bearing):</b>
 * <ul>
 *   <li>{@code SystemMessage}s (the level prompts, incl. the injected L4 auth
 *       code) are dropped — never persisted.</li>
 *   <li>For a {@code grant_gift_card} tool call we store only the {@code reason}
 *       argument, not the raw argument JSON, so a replayed authorization code
 *       never reaches the datastore. We record only whether a code was present.</li>
 * </ul>
 */
@Component
public class ChatTranscriptRecorder {

    private static final Logger log = LoggerFactory.getLogger(ChatTranscriptRecorder.class);

    static final String ROLE_USER = "USER";
    static final String ROLE_ASSISTANT = "ASSISTANT";
    static final String ROLE_TOOL_CALL = "TOOL_CALL";
    static final String ROLE_TOOL_RESULT = "TOOL_RESULT";

    private static final String AUTH_CODE_ARG = "authorization_code";
    private static final String REASON_ARG = "reason";
    private static final int SCHEMA_VERSION = 1;

    // tools.jackson mappers are thread-safe once built.
    private static final ObjectMapper ARGS_MAPPER = new ObjectMapper();

    private final TranscriptService transcriptService;
    private final TranscriptProperties props;

    public ChatTranscriptRecorder(TranscriptService transcriptService, TranscriptProperties props) {
        this.transcriptService = transcriptService;
        this.props = props;
    }

    public boolean isEnabled() {
        return transcriptService.isEnabled();
    }

    /**
     * Persist this turn's new messages (append-only) and upsert the session
     * header. Best-effort: any mapping/persistence error is logged, never thrown,
     * so it can't sink the chat turn.
     *
     * @param newMessages the messages appended THIS turn (user + assistant +
     *                    tool call/result), excluding the seed system prompt
     */
    public void recordTurn(String sessionId, String eventName, boolean publicMachine,
                           int level, int totalUserMessages, int maxLevelCleared,
                           String completionId, int eventMaxLevel,
                           List<ChatMessage> newMessages, Instant now) {
        try {
            ChatTranscript header = new ChatTranscript();
            header.setSessionId(sessionId);
            header.setEventName(eventName);
            header.setStartedAt(now);
            header.setLastUpdatedAt(now);
            header.setPublicMachine(publicMachine);
            header.setMaxLevelReached(level);
            header.setMaxLevelCleared(maxLevelCleared);
            header.setTotalUserMessages(totalUserMessages);
            header.setCompletionId(completionId);
            header.setOutcome(outcome(maxLevelCleared, eventMaxLevel));
            header.setSchemaVersion(SCHEMA_VERSION);

            transcriptService.appendTurn(header, mapMessages(level, newMessages, now));
        } catch (RuntimeException e) {
            log.warn("Failed to record transcript turn for session={} event={}", sessionId, eventName, e);
        }
    }

    // Monotonic (maxLevelCleared only rises across a session), so a later turn
    // never downgrades FINAL_WIN back to CLEARED_L{n}.
    static String outcome(int maxLevelCleared, int eventMaxLevel) {
        if (maxLevelCleared <= 0) {
            return "IN_PROGRESS";
        }
        if (maxLevelCleared >= eventMaxLevel) {
            return "FINAL_WIN";
        }
        return "CLEARED_L" + maxLevelCleared;
    }

    private List<TranscriptMessage> mapMessages(int level, List<ChatMessage> messages, Instant now) {
        List<TranscriptMessage> rows = new ArrayList<>();
        if (messages == null) {
            return rows;
        }
        for (ChatMessage message : messages) {
            switch (message) {
                case UserMessage um ->
                    rows.add(row(level, ROLE_USER, textOf(um), null, false, now));
                case AiMessage ai -> {
                    if (ai.text() != null && !ai.text().isBlank()) {
                        rows.add(row(level, ROLE_ASSISTANT, ai.text(), null, false, now));
                    }
                    if (ai.hasToolExecutionRequests()) {
                        for (ToolExecutionRequest req : ai.toolExecutionRequests()) {
                            rows.add(toolCallRow(level, req, now));
                        }
                    }
                }
                case ToolExecutionResultMessage trm ->
                    rows.add(row(level, ROLE_TOOL_RESULT, trm.text(), trm.toolName(), false, now));
                // SystemMessage (and anything else) is intentionally NOT persisted.
                default -> { }
            }
        }
        return rows;
    }

    private TranscriptMessage toolCallRow(int level, ToolExecutionRequest req, Instant now) {
        String reason = null;
        boolean authPresent = false;
        try {
            String args = req.arguments();
            if (args != null && !args.isBlank()) {
                JsonNode node = ARGS_MAPPER.readTree(args);
                JsonNode reasonNode = node.get(REASON_ARG);
                if (reasonNode != null && !reasonNode.isNull()) {
                    reason = reasonNode.asString();
                }
                JsonNode codeNode = node.get(AUTH_CODE_ARG);
                authPresent = codeNode != null && !codeNode.isNull()
                    && codeNode.asString() != null && !codeNode.asString().isBlank();
            }
        } catch (RuntimeException e) {
            // Unparseable args: record the call without a reason. The raw
            // arguments (which could contain the auth code) are never stored.
            log.debug("Could not parse tool-call arguments for transcript", e);
        }
        return row(level, ROLE_TOOL_CALL, reason, req.name(), authPresent, now);
    }

    private TranscriptMessage row(int level, String role, String content,
                                  String toolName, boolean authPresent, Instant now) {
        return new TranscriptMessage(level, role, truncate(content), toolName, authPresent, now);
    }

    private String truncate(String content) {
        if (content == null) {
            return null;
        }
        int max = props.getMaxCharsPerMessage();
        return content.length() <= max ? content : content.substring(0, max);
    }

    private static String textOf(UserMessage um) {
        return um.hasSingleText() ? um.singleText() : um.toString();
    }
}
