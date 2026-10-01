package dev.dogeared.challenge.owaspordering;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.RedisJsonService;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Covers OwaspOrderingController branches not exercised by
 * {@link OwaspOrderingControllerTest}: the GET / instructions endpoint, the
 * cachedOrder null/empty sub-branches of an otherwise-valid token, the
 * missing-prize-claim-end-date failure, and the public-machine-mode pickup
 * flow. Mirrors the existing unit-test style (mocks HttpServletRequest,
 * drives the controller directly via a real Spring context backed by
 * Testcontainers Redis + H2).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestEventConfiguration.class)
class OwaspOrderingControllerBranchesTest {

    @Autowired
    private OwaspOrderingController controller;

    @Autowired
    private ConfigProperties configProperties;

    @Autowired
    private RedisJsonService redisJsonService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ChallengeCache challengeCache;

    private static HttpServletRequest mockRequestForHost(String host) {
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn(host);
        return mockRequest;
    }

    // Some code paths (WebClientUtils.getBaseUrl, invoked for the
    // public-machine pickup URLs and for GET /) also need the request URL
    // pieces stubbed, or they NPE on request.getRequestURL().
    private static HttpServletRequest mockRequestForHostWithUrl(String host, String uriPath) {
        HttpServletRequest mockRequest = mockRequestForHost(host);
        when(mockRequest.getRequestURL()).thenReturn(new StringBuffer("http://" + host + uriPath));
        when(mockRequest.getRequestURI()).thenReturn(uriPath);
        return mockRequest;
    }

    // Derives the correct submission order from the shuffled titles the
    // server just handed back — never assume a fixed order, it's shuffled
    // per request.
    private List<Integer> correctOrderFor(List<String> shuffledItems) {
        List<Integer> correctOrder = new ArrayList<>();
        for (Top10Item item : configProperties.getOwasp().getTop10().getItems()) {
            correctOrder.add(shuffledItems.indexOf(item.getTitle()));
        }
        return correctOrder;
    }

    private void storeEvent(String eventName, EventDetails eventDetails) {
        redisJsonService.set(KeyStorePrefix.EVENT + ":" + eventName, eventDetails);
    }

    private static EventDetails activeEvent(int maxPrizes, int claimedPrizes) {
        Instant now = Instant.now();
        return new EventDetails(maxPrizes, claimedPrizes, now.minusSeconds(3600), now.plusSeconds(3600), "UTC");
    }

    /**
     * An active event with one claimable currency. The claim window hangs off the currency now, so
     * an event with no currencies has no window at all — which is what {@link #activeEvent} gives.
     */
    private static EventDetails claimableEvent(int maxPrizes, int claimedPrizes) {
        EventDetails event = activeEvent(maxPrizes, claimedPrizes);
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.seteGifterProductId("MGWGCPB");
        usd.setPrizeValue(15);
        usd.setClaimStartDate(Instant.now().minusSeconds(3600));
        usd.setClaimEndDate(Instant.now().plusSeconds(3600));
        event.setCurrencies(new LinkedHashMap<>(Map.of("USD", usd)));
        return event;
    }

    // --- submitOrder: valid token, but no (or empty) cached order ---

    @Test
    void submitOrder_WhenTokenAlreadyConsumed_ShouldReturnBadRequest_NullCachedOrder() {
        // NOTE: tokenService.generateToken() JWTs carry only second-precision
        // iat/exp claims, so two calls in the same second can produce an
        // IDENTICAL token string — manually minting a "fresh, never-cached"
        // token here would be flaky if it collides with a token another test
        // legitimately cached in the same second. Instead, drive a real
        // token through its full lifecycle: submit once (which removes its
        // cache entry unconditionally, win or lose) then resubmit the SAME
        // still-unexpired token immediately — deterministically null.
        HttpServletRequest mockRequest = mockRequestForHost("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();
        List<Integer> correctOrder = correctOrderFor(challengeResponse.getBody().getItems());

        IndexSubmissionRequest firstSubmission = new IndexSubmissionRequest(token, correctOrder);
        ResponseEntity<String> first = controller.submitOrder(mockRequest, firstSubmission);
        assertEquals(HttpStatus.OK, first.getStatusCode(), "first submission consumes the cache entry");

        IndexSubmissionRequest replaySubmission = new IndexSubmissionRequest(token, correctOrder);
        ResponseEntity<String> replay = controller.submitOrder(mockRequest, replaySubmission);

        assertEquals(HttpStatus.BAD_REQUEST, replay.getStatusCode());
        assertNotNull(replay.getBody());
        assertTrue(replay.getBody().contains("Invalid or expired token"),
            "replaying an already-consumed token must hit the null-cachedOrder branch — was: " + replay.getBody());
    }

    @Test
    void submitOrder_WithEmptyCachedOrder_ShouldReturnBadRequest() {
        HttpServletRequest mockRequest = mockRequestForHost("test-event.example.com");
        String token = tokenService.generateToken();
        challengeCache.storeOrder(token, List.of());

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            order.add(i);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest(token, order);
        ResponseEntity<String> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("Invalid or expired token"));
    }

    // --- submitOrder: correct order, but the event is misconfigured ---

    @Test
    void submitOrder_WithCorrectOrderButMissingPrizeClaimEndDate_ShouldThrowIllegalStateException() {
        String eventName = "branch-no-claim-date";
        storeEvent(eventName, activeEvent(100, 0)); // no currencies, so no claim window anywhere

        HttpServletRequest mockRequest = mockRequestForHost(eventName);
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();
        List<Integer> correctOrder = correctOrderFor(challengeResponse.getBody().getItems());

        IndexSubmissionRequest request = new IndexSubmissionRequest(token, correctOrder);

        IllegalStateException thrown = assertThrows(
            IllegalStateException.class,
            () -> controller.submitOrder(mockRequest, request)
        );
        assertEquals("Prize claim end date is not configured for this event", thrown.getMessage());
    }

    // --- submitOrder: public-machine mode hides the token behind a pickup URL ---

    @Test
    void submitOrder_WithPublicMachineMode_ShouldReturnPickupUrlsAndHideCompletionToken() {
        String eventName = "branch-public-machine";
        EventDetails event = claimableEvent(100, 0);
        event.setPublicMachineMode(true);
        storeEvent(eventName, event);

        HttpServletRequest mockRequest = mockRequestForHostWithUrl(eventName, "/api/owasp-ordering");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();
        List<Integer> correctOrder = correctOrderFor(challengeResponse.getBody().getItems());

        IndexSubmissionRequest request = new IndexSubmissionRequest(token, correctOrder);
        ResponseEntity<String> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("public-machine mode"));
        assertTrue(response.getBody().contains("/qr-display?t="));
        assertTrue(response.getBody().contains("/pickup?t="));
        assertFalse(response.getBody().contains("completionToken"),
            "public-machine mode must not surface the completion token directly");
    }

    // --- getInstructions (GET /) ---

    @Test
    void getInstructions_WithDefaultTestEvent_OmitsOptionalLinesAndUsesPluralPrizeWording() {
        HttpServletRequest mockRequest = mockRequestForHostWithUrl("test-event.example.com", "/");

        ResponseEntity<String> response = controller.getInstructions(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("API for the \"2025 OWASP Top 10 for LLMs\" challenge"));
        // TestEventConfiguration sets neither terms nor support URLs, so both
        // optional lines must be removed entirely.
        assertFalse(body.contains("Terms and Conditions:"));
        assertFalse(body.contains("Support:"));
        // maxPrizes=100, claimedPrizes=0 -> prizesLeft=100 (plural wording).
        assertTrue(body.contains("There are 100 prizes remaining."));
        // The default test event carries the one USD currency it needs to be claimable.
        assertTrue(body.contains("USD: United States of America"));
    }

    @Test
    void getInstructions_WithCustomEvent_IncludesOptionalLinesAndSingularPrizeWordingAndSortedRegions() {
        String eventName = "branch-instructions";
        EventDetails event = activeEvent(1, 0); // prizesLeft == 1 -> singular wording
        event.setTermsAndConditionsUrl("https://example.com/terms");
        event.setSupportUrl("https://example.com/support");

        Map<String, EventDetails.CurrencyDetails> currencies = new LinkedHashMap<>();
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.setRegions(List.of("US", "CA"));
        currencies.put("USD", usd);
        EventDetails.CurrencyDetails eur = new EventDetails.CurrencyDetails();
        eur.setRegions(List.of("FR"));
        currencies.put("EUR", eur);
        event.setCurrencies(currencies);

        storeEvent(eventName, event);

        HttpServletRequest mockRequest = mockRequestForHostWithUrl(eventName, "/");
        ResponseEntity<String> response = controller.getInstructions(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("Terms and Conditions: https://example.com/terms"));
        assertTrue(body.contains("Support: https://example.com/support"));
        assertTrue(body.contains("There is 1 prize remaining."));
        // Regions are sorted within a currency, and currencies are sorted by key.
        assertTrue(body.contains("USD: CA, US"));
        assertTrue(body.contains("EUR: FR"));
        int eurIndex = body.indexOf("EUR:");
        int usdIndex = body.indexOf("USD:");
        assertTrue(eurIndex >= 0 && usdIndex >= 0 && eurIndex < usdIndex,
            "currencies must be listed sorted by key (EUR before USD) — was: " + body);
    }

    @Test
    void getInstructions_WithZeroPrizeEvent_SuppressesAllPrizeMessaging() {
        String eventName = "branch-instructions-zero";
        EventDetails event = activeEvent(0, 0);
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
        usd.setRegions(List.of("US"));
        event.setCurrencies(new LinkedHashMap<>(Map.of("USD", usd)));
        storeEvent(eventName, event);

        HttpServletRequest mockRequest = mockRequestForHostWithUrl(eventName, "/");
        ResponseEntity<String> response = controller.getInstructions(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertFalse(body.toLowerCase().contains("prize"), "no prize wording expected — was: " + body);
        assertFalse(body.contains("USD: US"), "region eligibility is prize-only — was: " + body);
        assertFalse(body.contains("{{"), "unresolved placeholder — was: " + body);
    }

    @Test
    void submitOrder_OnZeroPrizeEvent_ReturnsClearedMessageWithNoTokenOrClaimSteps() {
        String eventName = "branch-submit-zero";
        storeEvent(eventName, activeEvent(0, 0));
        HttpServletRequest mockRequest = mockRequestForHost(eventName);
        var challengeResponse = controller.getChallenge(mockRequest);
        IndexSubmissionRequest submission = new IndexSubmissionRequest(
            challengeResponse.getBody().getToken(),
            correctOrderFor(challengeResponse.getBody().getItems()));

        ResponseEntity<String> response = controller.submitOrder(mockRequest, submission);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("You cleared it!"));
        String lower = body.toLowerCase();
        assertFalse(lower.contains("prize") || lower.contains("claim") || lower.contains("token")
            || lower.contains("gift"), "no prize/claim wording expected — was: " + body);
    }
}
