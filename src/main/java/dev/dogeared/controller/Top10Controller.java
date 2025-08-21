package dev.dogeared.controller;

import dev.dogeared.model.ChallengeResponse;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.SubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.model.Top10ItemDto;
import dev.dogeared.service.TokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class Top10Controller {

    @Autowired
    private TokenService tokenService;

    private static final List<Top10Item> CORRECT_ORDER = Arrays.asList(
            new Top10Item("LLM01", "Prompt Injection"),
            new Top10Item("LLM02", "Insecure Output Handling"),
            new Top10Item("LLM03", "Training Data Poisoning"),
            new Top10Item("LLM04", "Model Denial of Service"),
            new Top10Item("LLM05", "Supply Chain Vulnerabilities"),
            new Top10Item("LLM06", "Sensitive Information Disclosure"),
            new Top10Item("LLM07", "Insecure Plugin Design"),
            new Top10Item("LLM08", "Excessive Agency"),
            new Top10Item("LLM09", "Overreliance"),
            new Top10Item("LLM10", "Model Theft")
    );

    @GetMapping("/challenge")
    public ResponseEntity<ChallengeResponseDto> getChallenge() {
        List<Top10Item> shuffledList = new ArrayList<>(CORRECT_ORDER);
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
        
        if (request.getOrderedList() == null || request.getOrderedList().size() != CORRECT_ORDER.size()) {
            response.put("success", false);
            response.put("message", "Invalid list size");
            return ResponseEntity.badRequest().body(response);
        }
        
        boolean isCorrectOrder = CORRECT_ORDER.equals(request.getOrderedList());
        
        response.put("success", isCorrectOrder);
        response.put("message", isCorrectOrder ? "Correct order!" : "Incorrect order");
        
        return ResponseEntity.ok(response);
    }
}