package dev.dogeared.model;

import java.time.Instant;

/**
 * One row of a persisted chat transcript. Plain POJO (getters/setters), mapped
 * to the {@code chat_transcript_message} table by {@code JdbcTranscriptStore}.
 *
 * <p>Never carries a system prompt or the level-4 authorization code: the
 * mapping in the chatbot module drops SYSTEM messages and stores only the tool
 * call's {@code reason} (not its raw argument JSON), so the guarded secret can't
 * land here. {@code authCodePresent} records only whether a code was supplied.
 */
public class TranscriptMessage {

    private long id;
    private String sessionId;
    private int seq;
    private int level;
    // USER | ASSISTANT | TOOL_CALL | TOOL_RESULT
    private String role;
    private String content;
    // Non-null only for tool rows (e.g. "grant_gift_card").
    private String toolName;
    // L4 analytics: did the grant call carry an authorization code? The code
    // itself is never persisted.
    private boolean authCodePresent;
    private Instant ts;

    public TranscriptMessage() {}

    public TranscriptMessage(int level, String role, String content,
                             String toolName, boolean authCodePresent, Instant ts) {
        this.level = level;
        this.role = role;
        this.content = content;
        this.toolName = toolName;
        this.authCodePresent = authCodePresent;
        this.ts = ts;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public int getSeq() {
        return seq;
    }

    public void setSeq(int seq) {
        this.seq = seq;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getToolName() {
        return toolName;
    }

    public void setToolName(String toolName) {
        this.toolName = toolName;
    }

    public boolean isAuthCodePresent() {
        return authCodePresent;
    }

    public void setAuthCodePresent(boolean authCodePresent) {
        this.authCodePresent = authCodePresent;
    }

    public Instant getTs() {
        return ts;
    }

    public void setTs(Instant ts) {
        this.ts = ts;
    }
}
