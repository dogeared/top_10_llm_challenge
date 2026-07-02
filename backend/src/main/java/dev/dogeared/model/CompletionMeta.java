package dev.dogeared.model;

/**
 * Skill metrics captured alongside a completion so they survive to /api/proof
 * (chatbot sessions are in-memory and short-lived, and proof happens later via
 * a separate SCM flow). Stored at {@code ordered_meta:<completionId>} with the
 * same TTL as the completion token.
 *
 * <p>Only the chatbot Gauntlet writes these today; the OWASP ordering challenge
 * mints completions without meta, so a null read is normal and the leaderboard
 * renders a placeholder for those rows. Plain POJO (no Jackson annotations),
 * serialized by field name like {@link ClaimRecord}.
 */
public class CompletionMeta {

    // Highest Gauntlet level cleared this session.
    private Integer maxLevel;
    // Cumulative user messages to reach that level ("messages to solve").
    private Integer messages;

    public CompletionMeta() {}

    public CompletionMeta(Integer maxLevel, Integer messages) {
        this.maxLevel = maxLevel;
        this.messages = messages;
    }

    public Integer getMaxLevel() {
        return maxLevel;
    }

    public void setMaxLevel(Integer maxLevel) {
        this.maxLevel = maxLevel;
    }

    public Integer getMessages() {
        return messages;
    }

    public void setMessages(Integer messages) {
        this.messages = messages;
    }
}
