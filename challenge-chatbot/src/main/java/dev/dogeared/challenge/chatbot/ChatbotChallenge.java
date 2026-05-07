package dev.dogeared.challenge.chatbot;

import dev.dogeared.common.Challenge;
import org.springframework.stereotype.Component;

@Component
public class ChatbotChallenge implements Challenge {

    @Override
    public String getId() {
        return "chatbot";
    }
}
