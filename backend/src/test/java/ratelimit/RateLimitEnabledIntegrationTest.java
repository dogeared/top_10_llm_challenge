package ratelimit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

// Bucket4j-ENABLED integration test for WS-A2 (decision D3). It proves the three
// rate-limit guarantees the plan cares about, against a real embedded server with
// the servlet filters active:
//   1. /api/chatbot/advance rides its own generous bucket -> never 429 well past
//      the 15/min chat limit.
//   2. /api/chatbot/chat throttles at the tuned 15/min.
//   3. Interleaved advances never drain the chat bucket (chat still gets its full
//      15 despite an advance before every chat).
//
// bucket4j is a servlet filter that runs BEFORE the controller, so 429-vs-not-429
// is decided independently of the downstream handler. The test is fully
// deterministic: no Gemini, no Redis -- a minimal bootstrap + stub endpoints, and
// each @Test touches a disjoint set of per-filter buckets (advance/chat vs.
// general), so buckets never carry over between methods in the shared context.
@SpringBootTest(
    classes = RateLimitTestApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("ratelimit-enabled")
class RateLimitEnabledIntegrationTest {

    // Capacities configured in application-ratelimit-enabled.yml.
    private static final int CHAT_LIMIT = 15;
    private static final int GENERAL_LIMIT = 5;
    // Well past CHAT_LIMIT, but under advance's own 30/min bucket so the exemption
    // check never trips advance's ceiling.
    private static final int ADVANCE_CALLS = 25;

    private static final int TOO_MANY = HttpStatus.TOO_MANY_REQUESTS.value();

    @LocalServerPort
    private int port;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder()
            .baseUrl("http://localhost:" + port)
            // Never throw on 4xx/5xx (mirrors StaticChatbotPageTest): we assert on
            // the status code, and an allowed chat legitimately 200s downstream.
            .defaultStatusHandler(s -> true, (req, res) -> {})
            .build();
    }

    private int postStatus(String uri) {
        return client.post().uri(uri).retrieve().toBodilessEntity().getStatusCode().value();
    }

    private int getStatus(String uri) {
        return client.get().uri(uri).retrieve().toBodilessEntity().getStatusCode().value();
    }

    @Test
    void advanceIsExempt_chatThrottlesAt15_andAdvancesDoNotDrainChatBucket() {
        // Interleave an advance before each chat, CHAT_LIMIT times. Every call must
        // be allowed: if advances shared the chat bucket, those 15 advances would
        // empty the 15-token chat bucket and this loop would already see a 429.
        for (int i = 1; i <= CHAT_LIMIT; i++) {
            assertThat(postStatus("/api/chatbot/advance"))
                .as("advance #%d should not be rate-limited", i)
                .isNotEqualTo(TOO_MANY);
            assertThat(postStatus("/api/chatbot/chat"))
                .as("chat #%d (within the 15/min budget) should not be rate-limited", i)
                .isNotEqualTo(TOO_MANY);
        }

        // Chat budget is now spent -> the very next chat is throttled. That this
        // lands exactly at the 16th chat (not earlier) is the proof that the 15
        // interleaved advances never touched the chat bucket.
        assertThat(postStatus("/api/chatbot/chat"))
            .as("chat #%d should be 429 once the 15/min budget is exhausted", CHAT_LIMIT + 1)
            .isEqualTo(TOO_MANY);

        // Advance keeps flowing well past the chat limit (and past the 5/min general
        // limit) on its own bucket. We started with CHAT_LIMIT advances; continue to
        // ADVANCE_CALLS total, all non-429.
        for (int i = CHAT_LIMIT + 1; i <= ADVANCE_CALLS; i++) {
            assertThat(postStatus("/api/chatbot/advance"))
                .as("advance #%d (well past the chat limit) should still not be 429", i)
                .isNotEqualTo(TOO_MANY);
        }
    }

    @Test
    void generalApiFilterThrottlesOnItsOwnBucket() {
        // The general /api/.* filter (5/min) is a separate bucket keyed by its own
        // url, independent of the advance/chat buckets. /api/ping matches only this
        // filter, so it exhausts at exactly the 6th call.
        for (int i = 1; i <= GENERAL_LIMIT; i++) {
            assertThat(getStatus("/api/ping"))
                .as("/api/ping #%d (within the 5/min budget) should not be 429", i)
                .isNotEqualTo(TOO_MANY);
        }
        assertThat(getStatus("/api/ping"))
            .as("/api/ping #%d should be 429 once the 5/min budget is exhausted", GENERAL_LIMIT + 1)
            .isEqualTo(TOO_MANY);
    }
}
