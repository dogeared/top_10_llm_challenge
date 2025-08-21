package dev.dogeared.model;

import java.util.List;

public class ChallengeResponseDto {
    private List<Top10ItemDto> items;
    private String token;

    public ChallengeResponseDto() {}

    public ChallengeResponseDto(List<Top10ItemDto> items, String token) {
        this.items = items;
        this.token = token;
    }

    public List<Top10ItemDto> getItems() {
        return items;
    }

    public void setItems(List<Top10ItemDto> items) {
        this.items = items;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}