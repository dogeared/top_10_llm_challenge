package dev.dogeared.model;

import java.util.List;

public class ChallengeResponseDto {
    private List<String> items;
    private String token;

    public ChallengeResponseDto() {}

    public ChallengeResponseDto(List<String> items, String token) {
        this.items = items;
        this.token = token;
    }

    public List<String> getItems() {
        return items;
    }

    public void setItems(List<String> items) {
        this.items = items;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}