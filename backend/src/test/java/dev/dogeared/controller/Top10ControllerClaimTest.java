package dev.dogeared.controller;

import tools.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.ClaimRequestDto;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.egifter.EGifterOrdersRequest;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.RedisJsonService;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import dev.dogeared.service.TranscriptService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Top10ControllerClaimTest {

    @Mock
    private TokenService tokenService;

    @Mock
    private EGifterService egifterService;

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ChallengeCache challengeCache;

    @Mock
    private EventService eventService;

    @Mock
    private RedisJsonService redisJsonService;

    @Mock
    private SCMUserValidation mockSCMUserValidation;

    private ObjectMapper objectMapper;
    private Top10Controller controller;

    private static final String VALID_GITHUB_URL = "https://github.com/testuser/test-repo";
    private static final String TEST_USERNAME = "testuser";

    @BeforeEach
    void setUp() {
        // Initialize real ObjectMapper for JSON parsing.
        // Jackson 3 auto-registers modules via SPI; no findAndRegisterModules() needed.
        objectMapper = new ObjectMapper();

        controller = new Top10Controller(
            tokenService,
            egifterService,
            configProperties,
            eventService,
            objectMapper,
            redisJsonService,
            mock(TranscriptService.class)
        );

        // Setup SCM instances mock
        SCMUserValidation.instances.put(SCMUserValidation.SupportedSCM.GITHUB, mockSCMUserValidation);
        lenient().when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
    }

    @Nested
    class Step1_ValidateClaimIdAndToken {

        @Test
        void shouldFail_WhenClaimIdIsNull() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId(null);
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("claimId is required"));
        }

        @Test
        void shouldFail_WhenClaimIdIsEmpty() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("claimId is required"));
        }

        @Test
        void shouldFail_WhenClaimIdIsWhitespace() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("   ");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("claimId is required"));
        }

        @Test
        void shouldFail_WhenClaimTokenIsNull() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken(null);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("claimToken is required"));
        }

        @Test
        void shouldFail_WhenClaimTokenIsEmpty() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("claimToken is required"));
        }

        @Test
        void shouldFail_WhenClaimTokenIsWhitespace() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("   ");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("claimToken is required"));
        }
    }

    @Nested
    class Step2_ValidateClaimToken {

        @Test
        void shouldFail_WhenClaimTokenIsInvalid() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("invalid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("invalid-token")).thenReturn(false);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Invalid or expired claim token"));
        }

        @Test
        void shouldFail_WhenClaimTokenIsExpired() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("expired-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("expired-token")).thenReturn(false);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Invalid or expired claim token"));
        }
    }

    @Nested
    class Step3_LookupClaimRecord {

        @Test
        void shouldFail_WhenClaimRecordNotFound() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("nonexistent-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(null);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Claim record not found"));
        }
    }

    @Nested
    class Step4_VerifyClaimTokenMatch {

        @Test
        void shouldFail_WhenClaimTokenMismatch() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("submitted-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("submitted-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "stored-token-different",
                "USD",
                "https://github.com/testuser/test-repo"
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Claim token mismatch"));
        }
    }

    @Nested
    class Step5_ValidatePrizeClaimDateWindow {

        @Test
        void shouldFail_WhenPrizeClaimDatesNotConfigured() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            eventDetails.getCurrencies().get("USD").setClaimStartDate(null);
            eventDetails.getCurrencies().get("USD").setClaimEndDate(null);
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Prize claim dates are not configured"));
        }

        @Test
        void shouldFail_WhenPrizeClaimStartDateIsNull() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            eventDetails.getCurrencies().get("USD").setClaimStartDate(null);
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Prize claim dates are not configured"));
        }

        @Test
        void shouldFail_WhenBeforePrizeClaimStartDate() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            // Set start date to tomorrow
            eventDetails.getCurrencies().get("USD")
                .setClaimStartDate(Instant.now().plus(1, ChronoUnit.DAYS));
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Prize claiming has not started yet"));
        }

        @Test
        void shouldFail_WhenAfterPrizeClaimEndDate() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            // Set end date to yesterday
            eventDetails.getCurrencies().get("USD")
                .setClaimEndDate(Instant.now().minus(1, ChronoUnit.DAYS));
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Prize claiming has ended"));
        }

        @Test
        void shouldFail_WhenClaimCurrencyIsNotOnTheEvent() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();   // USD only
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "EUR",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Prize claim dates are not configured"));
        }

        @Test
        void shouldUseTheWindowOfTheClaimsOwnCurrency_notAnotherCurrencysWindow() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            // USD is still open; EUR closed yesterday. A EUR claim must be rejected on EUR's window
            // even though the event has an open currency.
            EventDetails eventDetails = createValidEventDetails();
            EventDetails.CurrencyDetails eur = new EventDetails.CurrencyDetails();
            eur.seteGifterProductId("456");
            eur.setPrizeValue(25);
            eur.setClaimStartDate(Instant.now().minus(7, ChronoUnit.DAYS));
            eur.setClaimEndDate(Instant.now().minus(1, ChronoUnit.DAYS));
            eventDetails.getCurrencies().put("EUR", eur);
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "EUR",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Prize claiming has ended"));
        }
    }

    @Nested
    class Step6_ExtractSCMDetails {

        @Test
        void shouldFail_WhenSCMProviderIsUnsupported() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            // Use a non-GitHub/GitLab URL
            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                "https://example.com/testuser/test-repo"
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Unsupported SCM provider"));
        }
    }

    @Nested
    class Step7_CheckDuplicateClaims {

        @Test
        void shouldFail_WhenUserAlreadyClaimedPrize() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);

            // Mock that user already has a prize
            lenient().when(tokenService.hasUserAlreadyWonPrize(anyString())).thenReturn(true);

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("You have already claimed your prize"));
        }
    }

    @Nested
    class Step8_OrderEGiftCard {

        @Test
        void shouldFail_WhenEGifterServiceFails() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);
            lenient().when(tokenService.hasUserAlreadyWonPrize(anyString())).thenReturn(false);

            // Mock eGifter service to throw exception
            lenient().when(egifterService.createOrder(any(EGifterOrdersRequest.class)))
                .thenThrow(new RuntimeException("eGifter API error"));

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.claim(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Failed to order eGift card"));
        }
    }

    @Nested
    class Step9_SuccessfulClaim {

        @Test
        void shouldSucceed_WhenAllValidationsPass() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);
            lenient().when(tokenService.hasUserAlreadyWonPrize(anyString())).thenReturn(false);

            // Mock successful eGifter response
            EGifterOrdersResponse egifterResponse = createMockEGifterResponse();
            lenient().when(egifterService.createOrder(any(EGifterOrdersRequest.class))).thenReturn(egifterResponse);

            var response = controller.claim(mockRequest, request);

            assertEquals(200, response.getStatusCode().value());
            assertNotNull(response.getBody());
            // Verify the response contains the claim link URL from the mock
            assertTrue(response.getBody().contains("https://egifter.com/claim/xyz"));
            assertTrue(response.getBody().contains("Congrats! You've claimed a prize!"));
            verify(tokenService).storePrizeCompletion(anyString(), anyString(), anyString(), any());
        }

        @Test
        void shouldSucceed_AndRemoveCompletionToken() {
            ClaimRequestDto request = new ClaimRequestDto();
            request.setClaimId("valid-claim-id");
            request.setClaimToken("valid-token");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            EventDetails eventDetails = createValidEventDetails();
            lenient().when(eventService.getEventDetails(anyString())).thenReturn(eventDetails);
            lenient().when(tokenService.isTokenValid("valid-token")).thenReturn(true);

            ClaimRecord claimRecord = new ClaimRecord(
                "valid-claim-id",
                Instant.now().toString(),
                "valid-token",
                "USD",
                VALID_GITHUB_URL
            );
            lenient().when(redisJsonService.get(anyString(), eq(ClaimRecord.class))).thenReturn(claimRecord);
            lenient().when(tokenService.hasUserAlreadyWonPrize(anyString())).thenReturn(false);

            EGifterOrdersResponse egifterResponse = createMockEGifterResponse();
            lenient().when(egifterService.createOrder(any(EGifterOrdersRequest.class))).thenReturn(egifterResponse);

            controller.claim(mockRequest, request);

            verify(tokenService).removeCompletionToken("valid-claim-id");
        }
    }

    // Helper methods

    private EventDetails createValidEventDetails() {
        EventDetails eventDetails = new EventDetails();
        eventDetails.setStartDate(Instant.now().minus(7, ChronoUnit.DAYS));
        eventDetails.setEndDate(Instant.now().plus(7, ChronoUnit.DAYS));
        eventDetails.setMaxPrizes(100);
        eventDetails.setClaimedPrizes(10);
        eventDetails.setTimezone("America/New_York");

        Map<String, EventDetails.CurrencyDetails> currencies = new HashMap<>();
        EventDetails.CurrencyDetails usdConfig = new EventDetails.CurrencyDetails();
        usdConfig.seteGifterProductId("123");
        usdConfig.setPrizeValue(25);
        usdConfig.setCulture("en-US");
        usdConfig.setRegions(List.of("US", "CA"));
        usdConfig.setClaimStartDate(Instant.now().minus(7, ChronoUnit.DAYS));
        usdConfig.setClaimEndDate(Instant.now().plus(7, ChronoUnit.DAYS));
        currencies.put("USD", usdConfig);

        eventDetails.setCurrencies(currencies);

        return eventDetails;
    }

    private EGifterOrdersResponse createMockEGifterResponse() {
        EGifterOrdersResponse response = new EGifterOrdersResponse();
        response.setId("order-123");
        response.setPoNumber("PO-456");

        EGifterOrdersResponse.LineItem lineItem = new EGifterOrdersResponse.LineItem();

        EGifterOrdersResponse.ClaimData claimData = new EGifterOrdersResponse.ClaimData();
        claimData.setId("claim-789");
        claimData.setClaimLink("https://egifter.com/claim/xyz");
        claimData.setClaimLinkChallengeAnswer("challenge-answer");

        lineItem.setClaimData(List.of(claimData));
        response.setLineItems(List.of(lineItem));

        return response;
    }
}
