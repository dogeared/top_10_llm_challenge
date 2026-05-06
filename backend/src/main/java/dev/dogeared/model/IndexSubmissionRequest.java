package dev.dogeared.model;

import java.util.List;

public class IndexSubmissionRequest {
    private String token;
    private List<Integer> orderedList;

    public IndexSubmissionRequest() {}

    public IndexSubmissionRequest(String token, List<Integer> orderedList) {
        this.token = token;
        this.orderedList = orderedList;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public List<Integer> getOrderedList() {
        return orderedList;
    }

    public void setOrderedList(List<Integer> orderedList) {
        this.orderedList = orderedList;
    }
}