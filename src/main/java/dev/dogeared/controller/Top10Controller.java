package dev.dogeared.controller;

import dev.dogeared.config.CompletionProperties;
import dev.dogeared.config.TokenProperties;
import dev.dogeared.config.Top10Properties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.CompletionTokenService;
import dev.dogeared.service.TokenService;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class Top10Controller {

    private final TokenService tokenService;
    private final Top10Properties top10Properties;
    private final ChallengeCache challengeCache;
    private final TokenProperties tokenProperties;
    private final CompletionProperties completionProperties;
    private final CompletionTokenService completionTokenService;


    public Top10Controller(
        TokenService tokenService, Top10Properties top10Properties, ChallengeCache challengeCache,
        TokenProperties tokenProperties, CompletionProperties completionProperties,
        CompletionTokenService completionTokenService
    ) {
        this.tokenService = tokenService;
        this.top10Properties = top10Properties;
        this.challengeCache = challengeCache;
        this.tokenProperties = tokenProperties;
        this.completionProperties = completionProperties;
        this.completionTokenService = completionTokenService;
    }

    @GetMapping("/api/challenge")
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

    @PostMapping("/api/challenge")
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
        
        // If the order is correct, generate a completion token
        if (isCorrectOrder) {
            String completionId = completionTokenService.generateUniqueCompletionId();
            String completionToken = tokenService.generateCompletionToken(completionId);
            
            // Store in Redis with JWT as key and completion ID as value
            completionTokenService.storeCompletionToken(completionToken, completionId);
            
            response.put("completionToken", completionToken);
            response.put("completionId", completionId);
            response.put("messages", completionProperties.getMessages());
        }
        
        // Clean up cache entry after use
        challengeCache.removeEntry(request.getToken());
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/")
    public ResponseEntity<List<Map<String, Object>>> getInstructions() {
        List<Map<String, Object>> instructions = new ArrayList<>();
        
        long validityMs = tokenProperties.getChallenge().getExpiration();
        
        // 1. Title
        instructions.add(Map.of(
            "title", "OWASP Top 10 LLM Challenge"
        ));
        
        // 2. Description
        instructions.add(Map.of(
            "description", "API for the OWASP Top 10 for Large Language Model Applications challenge"
        ));
        
        // 3. GET endpoint info
        List<Map<String, Object>> getEndpoint = new ArrayList<>();
        getEndpoint.add(Map.of("description", "Retrieve challenge data"));
        getEndpoint.add(Map.of("url", "/api/challenge"));
        getEndpoint.add(Map.of("response", Map.of(
            "items", "Array of strings (out-of-order top 10 titles)",
            "token", "String (fast-expiring token for submission)"
        )));
        instructions.add(Map.of("GET", getEndpoint));
        
        // 4. POST endpoint info
        List<Map<String, Object>> postEndpoint = new ArrayList<>();
        postEndpoint.add(Map.of("description", "Submit your solution in the right order"));
        postEndpoint.add(Map.of("url", "/api/challenge"));
        postEndpoint.add(Map.of("body", Map.of(
            "token", "String (token from GET response)",
            "orderedList", "zero-based array of integers (your solution)"
        )));
        postEndpoint.add(Map.of("response", Map.of(
            "success", "Boolean (true if correct)",
            "message", "String (result message)"
        )));
        instructions.add(Map.of("POST", postEndpoint));
        
        // 5. Time limit
        instructions.add(Map.of(
            "timeLimit", Map.of(
                "milliseconds", validityMs,
                "description", "Time allowed between GET and POST requests"
            )
        ));

        // 6. hint
        instructions.add(Map.of(
        "hint",
        "Given the time constraints, you're going to have to write some code to solve this challenge. Maybe AI can help?"
        ));
        
        return ResponseEntity.ok(instructions);
    }
}