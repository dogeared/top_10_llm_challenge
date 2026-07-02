package dev.dogeared.model;

public class ClaimRecord {

    private String claimId;
    private String timestamp;
    private String claimToken;
    private String currency;
    private String verifyUrl;
    // Stamped at proof time so /api/claim can find the pickup_claim reverse
    // index without parsing the verifyUrl. Null on records written before
    // this field existed — callers must null-check.
    private String completionId;
    // Leaderboard skill metrics, copied from the completion's CompletionMeta at
    // proof time. Null for OWASP-ordering wins and any record written before
    // this existed — the leaderboard renders a placeholder in that case. Set
    // via setters (not the constructors) to avoid churning every call site.
    private Integer maxLevel;
    private Integer messages;

    public ClaimRecord() {}

    public ClaimRecord(String claimId, String timestamp, String claimToken, String currency, String verifyUrl) {
        this(claimId, timestamp, claimToken, currency, verifyUrl, null);
    }

    public ClaimRecord(
        String claimId, String timestamp, String claimToken,
        String currency, String verifyUrl, String completionId
    ) {
        this.claimId = claimId;
        this.timestamp = timestamp;
        this.claimToken = claimToken;
        this.currency = currency;
        this.verifyUrl = verifyUrl;
        this.completionId = completionId;
    }

    public String getClaimId() {
        return claimId;
    }

    public void setClaimId(String claimId) {
        this.claimId = claimId;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public String getClaimToken() {
        return claimToken;
    }

    public void setClaimToken(String claimToken) {
        this.claimToken = claimToken;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getVerifyUrl() {
        return verifyUrl;
    }

    public void setVerifyUrl(String verifyUrl) {
        this.verifyUrl = verifyUrl;
    }

    public String getCompletionId() {
        return completionId;
    }

    public void setCompletionId(String completionId) {
        this.completionId = completionId;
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
