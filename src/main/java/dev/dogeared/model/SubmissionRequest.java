package dev.dogeared.model;

import java.util.List;

public class SubmissionRequest {
    private String token;
    private List<Top10Item> orderedList;

    public SubmissionRequest() {}

    public SubmissionRequest(String token, List<Top10Item> orderedList) {
        this.token = token;
        this.orderedList = orderedList;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public List<Top10Item> getOrderedList() {
        return orderedList;
    }

    public void setOrderedList(List<Top10Item> orderedList) {
        this.orderedList = orderedList;
    }
}