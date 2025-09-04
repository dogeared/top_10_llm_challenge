package dev.dogeared.model;

public class CompleteSubmissionRequest {

    String verifyUrl;

    public CompleteSubmissionRequest() {}

    public CompleteSubmissionRequest(String verifyUrl) {
        this.verifyUrl = verifyUrl;
    }

    public String getVerifyUrl() {
        return verifyUrl;
    }

    public void setVerifyUrl(String verifyUrl) {
        this.verifyUrl = verifyUrl;
    }
}
