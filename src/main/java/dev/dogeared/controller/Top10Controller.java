package dev.dogeared.controller;

import dev.dogeared.config.Top10Properties;
import dev.dogeared.model.ChallengeResponse;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.SubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.model.Top10ItemDto;
import dev.dogeared.service.TokenService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class Top10Controller {

    private final TokenService tokenService;
    private final Top10Properties top10Properties;

    public Top10Controller(TokenService tokenService, Top10Properties top10Properties) {
        this.tokenService = tokenService;
        this.top10Properties = top10Properties;
    }

    @GetMapping("/challenge")
    public ResponseEntity<ChallengeResponseDto> getChallenge() {
        List<Top10Item> shuffledList = new ArrayList<>(top10Properties.getItems());
        Collections.shuffle(shuffledList);
        
        List<Top10ItemDto> dtoList = new ArrayList<>();
        for (Top10Item item : shuffledList) {
            dtoList.add(new Top10ItemDto(item.getTitle()));
        }
        
        String token = tokenService.generateToken();
        
        return ResponseEntity.ok(new ChallengeResponseDto(dtoList, token));
    }

    @PostMapping("/challenge")
    public ResponseEntity<Map<String, Object>> submitOrder(@RequestBody SubmissionRequest request) {
        Map<String, Object> response = new HashMap<>();
        
        if (!tokenService.isTokenValid(request.getToken())) {
            response.put("success", false);
            response.put("message", "Invalid or expired token");
            return ResponseEntity.badRequest().body(response);
        }
        
        if (request.getOrderedList() == null || request.getOrderedList().size() != top10Properties.getItems().size()) {
            response.put("success", false);
            response.put("message", "Invalid list size");
            return ResponseEntity.badRequest().body(response);
        }
        
        boolean isCorrectOrder = top10Properties.getItems().equals(request.getOrderedList());
        
        response.put("success", isCorrectOrder);
        response.put("message", isCorrectOrder ? "Correct order!" : "Incorrect order");
        
        return ResponseEntity.ok(response);
    }
}