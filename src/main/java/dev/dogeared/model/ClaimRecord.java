package dev.dogeared.model;

public class ClaimRecord {

    private String claimId;
    private String timestamp;
    private String claimToken;
    private String currency;
    private String verifyUrl;

    public ClaimRecord() {}

    public ClaimRecord(String claimId, String timestamp, String claimToken, String currency, String verifyUrl) {
        this.claimId = claimId;
        this.timestamp = timestamp;
        this.claimToken = claimToken;
        this.currency = currency;
        this.verifyUrl = verifyUrl;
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
}
