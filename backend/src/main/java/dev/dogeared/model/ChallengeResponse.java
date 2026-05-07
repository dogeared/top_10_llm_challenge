package dev.dogeared.model;

import java.util.List;

public class ChallengeResponse {
    private List<Top10Item> items;
    private String token;

    public ChallengeResponse() {}

    public ChallengeResponse(List<Top10Item> items, String token) {
        this.items = items;
        this.token = token;
    }

    public List<Top10Item> getItems() {
        return items;
    }

    public void setItems(List<Top10Item> items) {
        this.items = items;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}