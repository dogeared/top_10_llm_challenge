package dev.dogeared.controller;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.CompletionTokenService;
import dev.dogeared.service.TokenService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    private final ConfigProperties configProperties;
    private final ChallengeCache challengeCache;
    private final CompletionTokenService completionTokenService;

    private final Logger log = LoggerFactory.getLogger(Top10Controller.class);

    public Top10Controller(
        TokenService tokenService, ConfigProperties configProperties, ChallengeCache challengeCache,
        CompletionTokenService completionTokenService
    ) {
        this.tokenService = tokenService;
        this.configProperties = configProperties;
        this.challengeCache = challengeCache;
        this.completionTokenService = completionTokenService;
    }

    @GetMapping("/api/challenge")
    public ResponseEntity<ChallengeResponseDto> getChallenge() {
        List<Top10Item> originalList = configProperties.getOwasp().getTop10().getItems();
        List<Top10Item> shuffledList = new ArrayList<>(originalList);
        Collections.shuffle(shuffledList);
        
        // Create the response with titles
        List<String> titlesList = new ArrayList<>();
        List<Integer> correctAnswer = new ArrayList<>();
        
        for (Top10Item shuffledItem : shuffledList) {
            titlesList.add(shuffledItem.getTitle());
        }
        
        // For each position in the correct order, find which shuffled position has that item
        for (int correctPos = 0; correctPos < originalList.size(); correctPos++) {
            Top10Item correctItem = originalList.get(correctPos);
            int shuffledPos = shuffledList.indexOf(correctItem);
            correctAnswer.add(shuffledPos);
        }
        
        String token = tokenService.generateToken();
        
        // Store the correct answer in cache with token as key
        challengeCache.storeOrder(token, correctAnswer);
        log.debug("Stored order for token {}: {}", token, correctAnswer);
        
        return ResponseEntity.ok(new ChallengeResponseDto(titlesList, token));
    }

    @PostMapping("/api/challenge")
    public ResponseEntity<Map<String, Object>> submitOrder(@RequestBody IndexSubmissionRequest request) {
        Map<String, Object> response = new HashMap<>();
        
        if (!tokenService.isTokenValid(request.getToken())) {
            response.put("success", false);
            response.put("messages", List.of("Invalid or expired token"));
            return ResponseEntity.badRequest().body(response);
        }
        
        // Get cached order for this token
        List<Integer> cachedOrder = challengeCache.getOrder(request.getToken());
        log.debug("Retrieved order for token {}: {}", request.getToken(), cachedOrder);
        if (cachedOrder == null) {
            response.put("success", false);
            response.put("messages", List.of("Invalid or expired token"));
            return ResponseEntity.badRequest().body(response);
        }

        boolean isCorrectOrder = cachedOrder.equals(request.getOrderedList());
        
        response.put("success", isCorrectOrder);
        
        // If the order is correct, generate a completion token
        if (isCorrectOrder) {
            String completionId = completionTokenService.generateUniqueCompletionId();
            String completionToken = tokenService.generateCompletionToken(completionId);
            
            // Store in Redis with JWT as key and completion ID as value
            completionTokenService.storeCompletionToken(completionToken, completionId);
            
            response.put("completionToken", completionToken);
            response.put("completionId", completionId);
            response.put("messages", configProperties.getCompletion().getMessages());
        } else {
            response.put("messages", List.of("Incorrect order.", "Please try again."));
        }
        
        // Clean up cache entry after use
        challengeCache.removeEntry(request.getToken());
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/")
    public ResponseEntity<List<Map<String, Object>>> getInstructions() {
        List<Map<String, Object>> instructions = new ArrayList<>();
        
        long validityMs = configProperties.getTokens().getChallenge().getExpiration();
        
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
        postEndpoint.add(Map.of("description", "Submit your solution: for each correct position, specify which shuffled position has that item"));
        postEndpoint.add(Map.of("url", "/api/challenge"));
        postEndpoint.add(Map.of("body", Map.of(
            "token", "String (token from GET response)",
            "orderedList", "Array of integers: orderedList[i] = shuffled position that has the item for correct position i"
        )));
        postEndpoint.add(Map.of("response", Map.of(
            "success", "Boolean (true if correct)",
            "messages", "Array of strings (result messages)"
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