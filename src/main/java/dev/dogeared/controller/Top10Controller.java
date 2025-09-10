package dev.dogeared.controller;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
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
    private final ObjectMapper objectMapper = new ObjectMapper();
    

    private static String instructions = "";

    private final Logger log = LoggerFactory.getLogger(Top10Controller.class);

    public Top10Controller(
        TokenService tokenService, ConfigProperties configProperties, ChallengeCache challengeCache
    ) {
        this.tokenService = tokenService;
        this.configProperties = configProperties;
        this.challengeCache = challengeCache;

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
                        String.valueOf(configProperties.getApplication().getTokens().getChallenge().getExpiration())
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
            String completionId = tokenService.generateUniqueCompletionId();
            String completionToken = tokenService.generateCompletionToken(completionId);
            
            // Store in Redis with JWT as key and completion ID as value
            tokenService.storeCompletionToken(completionToken, completionId);
            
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
        response.put("success", false);

        if (request.getVerifyUrl() == null || request.getVerifyUrl().trim().isEmpty()) {
            response.put("messages", List.of("URL is required"));
            return ResponseEntity.badRequest().body(response);
        }

        String verifyUrl = request.getVerifyUrl().trim();
        int minDays = configProperties.getApplication().getScmAccountMinDays();

        SCMUserValidation.SupportedSCM scm;
        try {
            scm = SCMUserValidation.determineSCMProvider(verifyUrl);
        } catch (IllegalArgumentException e) {
            response.put("messages", List.of("Unsupported SCM provider in URL: " + verifyUrl));
            return ResponseEntity.badRequest().body(response);
        }

        SCMUserValidation scmUserValidationService = SCMUserValidation.instances.get(scm);
        if (scmUserValidationService == null) {
            response.put("messages", List.of("Unsupported SCM provider in URL: " + verifyUrl));
            return ResponseEntity.badRequest().body(response);
        }
        String scmUsername = scmUserValidationService.extractUsernameFromUrl(verifyUrl);
        
        // Check if user has already won a prize
        if (tokenService.hasUserAlreadyWonPrize(scm.name(), scmUsername)) {
            response.put("messages", List.of("You have already won your prize. Each user can only win once."));
            return ResponseEntity.badRequest().body(response);
        }
        
        boolean isAccountOldEnough = scmUserValidationService.isAccountOldEnough(scmUsername, minDays);

        if (!isAccountOldEnough) {
            response.put("messages", List.of("SCM account is not old enough (minimum " + minDays + " days required)"));
            return ResponseEntity.badRequest().body(response);
        }

        try {
            // Verify URL is publicly available and retrieve content (limited to by completionFileMaxSize)
            String content = scmUserValidationService.fetchContent(verifyUrl, configProperties.getApplication().getCompletionFileMaxSize());
            
            if (content == null) {
                response.put("messages", List.of("Failed to retrieve content from URL"));
                return ResponseEntity.badRequest().body(response);
            }

            // Convert retrieved content to JSON
            try {
                JsonNode contentNode = objectMapper.readTree(content);
                
                // Extract completionToken from JSON
                JsonNode completionTokenNode = contentNode.get("completionToken");
                if (completionTokenNode == null || completionTokenNode.isNull()) {
                    response.put("messages", List.of("completionToken not found in content"));
                    return ResponseEntity.badRequest().body(response);
                }
                
                String completionToken = completionTokenNode.asText();
                if (completionToken == null || completionToken.trim().isEmpty()) {
                    response.put("messages", List.of("completionToken is empty"));
                    return ResponseEntity.badRequest().body(response);
                }
                
                // Validate JWT and ensure it's not expired
                if (!tokenService.isTokenValid(completionToken)) {
                    response.put("messages", List.of("Invalid or expired completion token"));
                    return ResponseEntity.badRequest().body(response);
                }
                
                // Look up the completion token in Redis
                String completionId = tokenService.getCompletionId(completionToken);
                if (completionId == null) {
                    response.put("messages", List.of("Completion token not found"));
                    return ResponseEntity.badRequest().body(response);
                }
                
                // Store prize completion record in Redis
                tokenService.storePrizeCompletion(scm.name(), scmUsername, verifyUrl);
                
                // Remove the completion token from Redis since it's been successfully used
                tokenService.removeCompletionToken(completionToken);
                
                // TODO: Generate new prize token and return to user
                
                response.put("success", true);
                response.put("messages", List.of("URL verification successful"));
                response.put("completionId", completionId);
            } catch (Exception jsonException) {
                response.put("messages", List.of("Failed to parse content as JSON: " + jsonException.getMessage()));
                return ResponseEntity.badRequest().body(response);
            }

        } catch (Exception e) {
            log.error("Error processing URL verification", e);
            response.put("messages", List.of("Failed to process URL: " + e.getMessage()));
            return ResponseEntity.badRequest().body(response);
        }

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