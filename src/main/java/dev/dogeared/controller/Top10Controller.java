package dev.dogeared.controller;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.CompletionTokenService;
import dev.dogeared.service.TokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
public class Top10Controller {

    private final TokenService tokenService;
    private final ConfigProperties configProperties;
    private final ChallengeCache challengeCache;
    private final CompletionTokenService completionTokenService;

    private static String instructions = "";

    private final Logger log = LoggerFactory.getLogger(Top10Controller.class);

    public Top10Controller(
        TokenService tokenService, ConfigProperties configProperties, ChallengeCache challengeCache,
        CompletionTokenService completionTokenService
    ) {
        this.tokenService = tokenService;
        this.configProperties = configProperties;
        this.challengeCache = challengeCache;
        this.completionTokenService = completionTokenService;

        try {
            InputStream inputStream = getClass().getClassLoader().getResourceAsStream("instructions.tmplt.txt");
            instructions = new String(inputStream.readAllBytes());
            instructions = instructions
                .replaceAll(
                    "\\{\\{application.base-url\\}\\}",
                    String.valueOf(configProperties.getApplication().getBaseUrl())
                )
                    .replaceAll(
                        "\\{\\{tokens.challenge.expiration\\}\\}",
                        String.valueOf(configProperties.getTokens().getChallenge().getExpiration())
                    );
        } catch (Exception e) {
            log.error("Failed to load instructions template", e);
        }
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

    @PostMapping("/api/complete")
    public ResponseEntity<Map<String, Object>> completeOrder(@RequestBody CompleteSubmissionRequest request) {
        Map<String, Object> response = new HashMap<>();

        response.put("success", true);
        response.put("messages", List.of("Coming soon!"));
        return ResponseEntity.ok(response);
    }


    @GetMapping("/")
    public ResponseEntity<String> getInstructions() {
        return ResponseEntity
            .status(HttpStatus.OK)
            .contentType(MediaType.TEXT_PLAIN)
            .body(instructions);
    }
}