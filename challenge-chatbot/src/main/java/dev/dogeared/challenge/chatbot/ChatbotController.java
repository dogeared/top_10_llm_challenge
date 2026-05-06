package dev.dogeared.challenge.chatbot;

import dev.dogeared.service.EventUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class ChatbotController {

    private final ChatbotService chatbotService;

    public ChatbotController(ChatbotService chatbotService) {
        this.chatbotService = chatbotService;
    }

    @PostMapping("/api/chatbot/chat")
    public ResponseEntity<ChatResponse> chat(
        HttpServletRequest request,
        @RequestBody ChatRequest chatRequest
    ) {
        String eventName = EventUtils.getEventName(request);
        String sessionId = chatRequest.sessionId() != null
            ? chatRequest.sessionId()
            : UUID.randomUUID().toString();

        ChatResponse response = chatbotService.chat(sessionId, eventName, chatRequest.message());
        return ResponseEntity.ok(response);
    }
}
