package dev.dogeared.challenge.owaspordering;

import dev.dogeared.common.Challenge;
import org.springframework.stereotype.Component;

@Component
public class OwaspOrderingChallenge implements Challenge {

    @Override
    public String getId() {
        return "owasp-ordering";
    }
}
