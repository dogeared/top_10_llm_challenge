package dev.dogeared.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Completion {

    private String timestamp;
    private String verifyUrl;
    private String completionId;
    private PrizeInfo prizeInfo;

    public Completion() {
        this.timestamp = Instant.now().toString();
    }

    public Completion(String verifyUrl, String completionId, PrizeInfo prizeInfo) {
        this();
        this.verifyUrl = verifyUrl;
        this.completionId = completionId;
        this.prizeInfo = prizeInfo;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public Instant getTimestampAsInstant() {
        return Instant.parse(timestamp);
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

    public PrizeInfo getPrizeInfo() {
        return prizeInfo;
    }

    public void setPrizeInfo(PrizeInfo prizeInfo) {
        this.prizeInfo = prizeInfo;
    }

    public static class PrizeInfo {
        private String orderId;
        private String poNumber;
        private String claimId;
        private String claimLink;
        private String claimLinkChallengeAnswer;

        public PrizeInfo() {}

        public PrizeInfo(String orderId, String poNumber, String claimId,
                        String claimLink, String claimLinkChallengeAnswer) {
            this.orderId = orderId;
            this.poNumber = poNumber;
            this.claimId = claimId;
            this.claimLink = claimLink;
            this.claimLinkChallengeAnswer = claimLinkChallengeAnswer;
        }

        public String getOrderId() {
            return orderId;
        }

        public void setOrderId(String orderId) {
            this.orderId = orderId;
        }

        public String getPoNumber() {
            return poNumber;
        }

        public void setPoNumber(String poNumber) {
            this.poNumber = poNumber;
        }

        public String getClaimId() {
            return claimId;
        }

        public void setClaimId(String claimId) {
            this.claimId = claimId;
        }

        public String getClaimLink() {
            return claimLink;
        }

        public void setClaimLink(String claimLink) {
            this.claimLink = claimLink;
        }

        public String getClaimLinkChallengeAnswer() {
            return claimLinkChallengeAnswer;
        }

        public void setClaimLinkChallengeAnswer(String claimLinkChallengeAnswer) {
            this.claimLinkChallengeAnswer = claimLinkChallengeAnswer;
        }
    }
}