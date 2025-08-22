package dev.dogeared.controller;

import dev.dogeared.config.Top10Properties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.TokenService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class Top10Controller {

    private final TokenService tokenService;
    private final Top10Properties top10Properties;
    private final ChallengeCache challengeCache;

    public Top10Controller(TokenService tokenService, Top10Properties top10Properties, ChallengeCache challengeCache) {
        this.tokenService = tokenService;
        this.top10Properties = top10Properties;
        this.challengeCache = challengeCache;
    }

    @GetMapping("/challenge")
    public ResponseEntity<ChallengeResponseDto> getChallenge() {
        List<Top10Item> originalList = top10Properties.getItems();
        List<Top10Item> shuffledList = new ArrayList<>(originalList);
        Collections.shuffle(shuffledList);
        
        // Create the response with titles
        List<String> titlesList = new ArrayList<>();
        List<Integer> orderIndexes = new ArrayList<>();
        
        for (Top10Item shuffledItem : shuffledList) {
            titlesList.add(shuffledItem.getTitle());
            // Find the original index of this item
            orderIndexes.add(originalList.indexOf(shuffledItem));
        }
        
        String token = tokenService.generateToken();
        
        // Store the order in cache with token as key
        challengeCache.storeOrder(token, orderIndexes);
        
        return ResponseEntity.ok(new ChallengeResponseDto(titlesList, token));
    }

    @PostMapping("/challenge")
    public ResponseEntity<Map<String, Object>> submitOrder(@RequestBody IndexSubmissionRequest request) {
        Map<String, Object> response = new HashMap<>();
        
        if (!tokenService.isTokenValid(request.getToken())) {
            response.put("success", false);
            response.put("message", "Invalid or expired token");
            return ResponseEntity.badRequest().body(response);
        }
        
        // Get cached order for this token
        List<Integer> cachedOrder = challengeCache.getOrder(request.getToken());
        if (cachedOrder == null) {
            response.put("success", false);
            response.put("message", "Invalid or expired session");
            return ResponseEntity.badRequest().body(response);
        }
        
        if (request.getOrderedList() == null || request.getOrderedList().size() != top10Properties.getItems().size()) {
            response.put("success", false);
            response.put("message", "Invalid list size");
            return ResponseEntity.badRequest().body(response);
        }

        boolean isCorrectOrder = cachedOrder.equals(request.getOrderedList());
        
        response.put("success", isCorrectOrder);
        response.put("message", isCorrectOrder ? "Correct order!" : "Incorrect order");
        
        // Clean up cache entry after use
        challengeCache.removeEntry(request.getToken());
        
        return ResponseEntity.ok(response);
    }
}