package ratelimit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

// Stand-in endpoints for the rate-limit filter to pass through to on a
// non-throttled request, so "allowed" is an unambiguous 200 rather than a 404.
// The bucket4j filter runs before the controller and matches on URL alone, so
// these bodies are irrelevant to what the test asserts (429 vs. not). The URLs
// mirror the real chatbot endpoints the filters target.
@RestController
class RateLimitStubController {

    @PostMapping("/api/chatbot/advance")
    public String advance() {
        return "ok";
    }

    @PostMapping("/api/chatbot/chat")
    public String chat() {
        return "ok";
    }

    // Represents "some other /api/* endpoint" for the general 5/min filter.
    @GetMapping("/api/ping")
    public String ping() {
        return "ok";
    }
}
