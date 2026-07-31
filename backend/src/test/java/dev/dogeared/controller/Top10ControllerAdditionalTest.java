package dev.dogeared.controller;

import tools.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.ClaimRequestDto;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.RedisJsonService;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import dev.dogeared.service.TranscriptService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers Top10Controller branches not exercised by
 * Top10ControllerProofTest/Top10ControllerClaimTest: the "already submitted
 * proof" duplicate-claim guard, the unconfigured prizeClaimEndDate guard, the
 * best-effort swallow around EventService.claimPrize failing after a
 * successful order, and /api/claim writing the pickup_claim reverse index
 * when the resumed ClaimRecord carries a non-null completionId.
 */
@ExtendWith(MockitoExtension.class)
class Top10ControllerAdditionalTest {

    @Mock
    private TokenService tokenService;

    @Mock
    private EGifterService egifterService;

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Application applicationConfig;

    @Mock
    private ConfigProperties.Tokens tokens;

    @Mock
    private ConfigProperties.Tokens.Challenge challenge;

    @Mock
    private EventService eventService;

    @Mock
    private RedisJsonService redisJsonService;

    @Mock
    private SCMUserValidation mockSCMUserValidation;

    private ObjectMapper objectMapper;
    private Top10Controller controller;

    private static final String VALID_GITHUB_URL =
        "https://github.com/testuser/test-repo/blob/main/completion.json";
    private static final String VALID_COMPLETION_TOKEN = "valid.jwt.token";
    private static final String VALID_COMPLETION_ID = "420ac093-ee7a-479b-8f67-6643322e5a8e";
    private static final String TEST_USERNAME = "testuser";
    private static final String VALID_CURRENCY = "USD";
    private static final String VALID_JSON_CONTENT =
        "{\"completionToken\": \"" + VALID_COMPLETION_TOKEN + "\", \"completionId\": \""
            + VALID_COMPLETION_ID + "\", \"currency\": \"" + VALID_CURRENCY + "\"}";

    private EventDetails mockEventDetails;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();

        lenient().when(configProperties.getApplication()).thenReturn(applicationConfig);
        lenient().when(applicationConfig.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getChallenge()).thenReturn(challenge);
        lenient().when(challenge.getExpiration()).thenReturn(300000L);
        lenient().when(applicationConfig.getScmAccountMinDays()).thenReturn(30);
        lenient().when(applicationConfig.getCompletionFileMaxSize()).thenReturn(1024);

        mockEventDetails = new EventDetails(
            100, 50, Instant.now().minusSeconds(3600), Instant.now().plusSeconds(3600), "UTC"
        );
        Map<String, EventDetails.CurrencyDetails> currencies = new java.util.HashMap<>();
        EventDetails.CurrencyDetails usdCurrency = new EventDetails.CurrencyDetails();
        usdCurrency.setPrizeValue(15);
        usdCurrency.seteGifterProductId("test-product-id");
        usdCurrency.setCulture("en-US");
        usdCurrency.setRegions(List.of("US", "CA"));
        usdCurrency.setClaimStartDate(Instant.now().minusSeconds(1800));
        usdCurrency.setClaimEndDate(Instant.now().plusSeconds(7200));
        currencies.put("USD", usdCurrency);
        mockEventDetails.setCurrencies(currencies);

        lenient().when(eventService.getValidatedEventDetails(any(HttpServletRequest.class)))
            .thenReturn(mockEventDetails);
        lenient().when(eventService.getEventDetails(anyString())).thenReturn(mockEventDetails);
        lenient().when(eventService.claimPrize(anyString())).thenAnswer(invocation -> null);

        controller = new Top10Controller(
            tokenService, egifterService, configProperties, eventService,
            objectMapper, redisJsonService, mock(TranscriptService.class)
        );

        SCMUserValidation.instances.put(SCMUserValidation.SupportedSCM.GITHUB, mockSCMUserValidation);
    }

    private HttpServletRequest mockRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        lenient().when(request.getServerName()).thenReturn("test-event.example.com");
        return request;
    }

    private void setupProofMocksThroughUsernameCheck() throws Exception {
        when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
        lenient().when(tokenService.hasUserAlreadyWonPrize(anyString())).thenReturn(false);
    }

    // --- proof(): duplicate-claim guard ---

    @Test
    void proof_fails_whenAMatchingClaimAlreadyExistsForThisVerifyUrl() throws Exception {
        setupProofMocksThroughUsernameCheck();

        ClaimRecord existingClaim = new ClaimRecord(
            "existing-claim-id", Instant.now().toString(), "existing-token", "USD", VALID_GITHUB_URL
        );
        when(tokenService.getClaimsByPattern(anyString(), org.mockito.ArgumentMatchers.eq(1000)))
            .thenReturn(List.of(existingClaim));

        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl(VALID_GITHUB_URL);

        VerificationException exception = assertThrows(
            VerificationException.class,
            () -> controller.proof(mockRequest(), request)
        );

        assertTrue(exception.getMessage().contains("You have already submitted proof"));
        // Must not proceed to account-age / content-fetch once a duplicate is found.
        verify(mockSCMUserValidation, org.mockito.Mockito.never()).isAccountOldEnough(anyString(), org.mockito.ArgumentMatchers.anyInt());
    }

    // --- proof(): unconfigured claim window guard (on the chosen currency) ---

    @Test
    void proof_throwsIllegalState_whenPrizeClaimEndDateIsNotConfigured() throws Exception {
        setupProofMocksThroughUsernameCheck();
        when(tokenService.getClaimsByPattern(anyString(), org.mockito.ArgumentMatchers.eq(1000)))
            .thenReturn(List.of());
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440099");

        // Validation only checks startDate/endDate, not the prize-claim window, so
        // this is reachable even though getValidatedEventDetails already ran.
        mockEventDetails.getCurrencies().get("USD").setClaimEndDate(null);

        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl(VALID_GITHUB_URL);

        IllegalStateException exception = assertThrows(
            IllegalStateException.class,
            () -> controller.proof(mockRequest(), request)
        );

        assertTrue(exception.getMessage().contains("Prize claim dates are not configured for currency USD"));
    }

    // --- proof(): claimPrize failure is swallowed ---

    @Test
    void proof_stillSucceeds_whenEventServiceClaimPrizeFailsAfterOrderSuccess() throws Exception {
        setupProofMocksThroughUsernameCheck();
        when(tokenService.getClaimsByPattern(anyString(), org.mockito.ArgumentMatchers.eq(1000)))
            .thenReturn(List.of());
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440098");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
        when(eventService.claimPrize(anyString())).thenThrow(new RuntimeException("prize count update failed"));

        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl(VALID_GITHUB_URL);

        ResponseEntity<String> response = controller.proof(mockRequest(), request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        // The claim itself must still be persisted even though the prize-count update failed.
        verify(redisJsonService).set(anyString(), any(ClaimRecord.class));
    }

    // --- claim(): pickup_claim reverse index refresh when completionId is present ---

    @Test
    void claim_refreshesPickupClaimRef_whenResumedClaimRecordCarriesACompletionId() {
        ClaimRequestDto request = new ClaimRequestDto();
        request.setClaimId("valid-claim-id");
        request.setClaimToken("valid-token");

        when(tokenService.isTokenValid("valid-token")).thenReturn(true);

        ClaimRecord claimRecord = new ClaimRecord(
            "valid-claim-id", Instant.now().toString(), "valid-token", "USD",
            VALID_GITHUB_URL, VALID_COMPLETION_ID
        );
        when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);
        when(tokenService.hasUserAlreadyWonPrize(anyString())).thenReturn(false);
        when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);

        EGifterOrdersResponse egifterResponse = new EGifterOrdersResponse();
        egifterResponse.setId("order-123");
        egifterResponse.setPoNumber("PO-456");
        EGifterOrdersResponse.ClaimData claimData = new EGifterOrdersResponse.ClaimData();
        claimData.setId("claim-789");
        claimData.setClaimLink("https://egifter.com/claim/xyz");
        claimData.setClaimLinkChallengeAnswer("challenge-answer");
        EGifterOrdersResponse.LineItem lineItem = new EGifterOrdersResponse.LineItem();
        lineItem.setClaimData(List.of(claimData));
        egifterResponse.setLineItems(List.of(lineItem));
        when(egifterService.createOrder(any())).thenReturn(egifterResponse);

        ResponseEntity<String> response = controller.claim(mockRequest(), request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(tokenService).storePickupClaimRef(
            anyString(), eq(VALID_COMPLETION_ID), any(PickupClaimRef.class)
        );
    }
}
