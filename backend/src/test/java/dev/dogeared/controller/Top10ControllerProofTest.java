package dev.dogeared.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.CompletionMeta;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import dev.dogeared.service.TranscriptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Top10ControllerProofTest {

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
    private ChallengeCache challengeCache;
    
    @Mock
    private SCMUserValidation mockSCMUserValidation;

    @Mock
    private dev.dogeared.service.RedisJsonService redisJsonService;

    private ObjectMapper objectMapper;

    private Top10Controller controller;
    
    private static final String VALID_GITHUB_URL = "https://github.com/testuser/test-repo/blob/main/completion.json";
    private static final String VALID_COMPLETION_TOKEN = "valid.jwt.token";
    // needs to be a valid UUID
    private static final String VALID_COMPLETION_ID = "420ac093-ee7a-479b-8f67-6643322e5a8e";
    private static final String TEST_USERNAME = "testuser";
    private static final String VALID_CURRENCY = "USD";
    private static final String VALID_JSON_CONTENT = "{\"completionToken\": \"" + VALID_COMPLETION_TOKEN + "\", \"completionId\": \"" + VALID_COMPLETION_ID + "\", \"currency\": \"" + VALID_CURRENCY + "\"}";

    // Helper method to generate completion key for tests
    private String getCompletionKey(HttpServletRequest request) {
        return EventUtils.getCompletionKey(request, KeyStorePrefix.COMPLETE.toString(), "GITHUB", TEST_USERNAME);
    }

    @BeforeEach
    void setUp() {
        // Initialize real ObjectMapper for JSON parsing.
        // Jackson 3 auto-registers modules via SPI; no findAndRegisterModules() needed.
        objectMapper = new ObjectMapper();

        // Setup mock configuration for constructor
        lenient().when(configProperties.getApplication()).thenReturn(applicationConfig);
        lenient().when(applicationConfig.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getChallenge()).thenReturn(challenge);
        lenient().when(challenge.getExpiration()).thenReturn(300000L); // 5 minutes

        // Setup additional configuration for tests (using lenient to avoid unnecessary stubbing warnings)
        lenient().when(applicationConfig.getScmAccountMinDays()).thenReturn(30);
        lenient().when(applicationConfig.getCompletionFileMaxSize()).thenReturn(1024);

        // Create controller after mocks are set up (adding mock EventService)
        EventService mockEventService = mock(EventService.class);
        // Setup EventDetails mock to return a valid EventDetails with prizeValue
        EventDetails mockEventDetails = new EventDetails(100, 50,
            java.time.Instant.now().minusSeconds(3600),
            java.time.Instant.now().plusSeconds(3600),
            "UTC");

        // Set prize claim dates (required for proof endpoint)
        mockEventDetails.setPrizeClaimStartDate(java.time.Instant.now().minusSeconds(1800)); // started 30 min ago
        mockEventDetails.setPrizeClaimEndDate(java.time.Instant.now().plusSeconds(7200)); // ends in 2 hours

        // Add currencies to EventDetails
        Map<String, EventDetails.CurrencyDetails> currencies = new java.util.HashMap<>();
        EventDetails.CurrencyDetails usdCurrency = new EventDetails.CurrencyDetails();
        usdCurrency.setPrizeValue(15);
        usdCurrency.seteGifterProductId("test-product-id");
        usdCurrency.setCulture("en-US");
        usdCurrency.setRegions(List.of("US", "CA"));
        currencies.put("USD", usdCurrency);
        mockEventDetails.setCurrencies(currencies);

        lenient().when(mockEventService.getValidatedEventDetails(any(HttpServletRequest.class)))
            .thenReturn(mockEventDetails);
        lenient().when(mockEventService.claimPrize(anyString())).thenAnswer(invocation -> null);

        controller = new Top10Controller(tokenService, egifterService, configProperties, mockEventService, objectMapper, redisJsonService, mock(TranscriptService.class));

        // Setup SCM instances mock
        SCMUserValidation.instances.put(SCMUserValidation.SupportedSCM.GITHUB, mockSCMUserValidation);
    }

    @Nested
    class Step1_ValidateAndExtractUrl {
        
        @Test
        void shouldSucceed_WhenUrlIsValid() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            // Mock all subsequent steps to pass
            setupSuccessfulMocks();

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);

            // Debug: print the actual response if it fails
            if (response.getStatusCode() != HttpStatus.OK) {
                System.out.println("DEBUG: Response status: " + response.getStatusCode());
                System.out.println("DEBUG: Response body: " + response.getBody());
            }

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
        }
        
        @Test
        void shouldFail_WhenUrlIsNull() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(null);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("URL is required"));
        }
        
        @Test
        void shouldFail_WhenUrlIsEmpty() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl("");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("URL is required"));
        }
        
        @Test
        void shouldFail_WhenUrlIsWhitespace() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl("   ");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("URL is required"));
        }
    }

    @Nested
    class Step2_ValidateSCMProvider {
        
        @Test
        void shouldSucceed_WhenGitHubUrlIsValid() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            setupSuccessfulMocks();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
        }
        
        @Test
        void shouldFail_WhenSCMProviderIsUnsupported() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl("https://example.com/not-supported");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Unsupported SCM provider"));
        }
        
        @Test
        void shouldFail_WhenSCMServiceIsUnavailable() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            // Remove the mock service to simulate unavailability
            SCMUserValidation.instances.remove(SCMUserValidation.SupportedSCM.GITHUB);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Unsupported SCM provider"));

            // Restore for other tests
            SCMUserValidation.instances.put(SCMUserValidation.SupportedSCM.GITHUB, mockSCMUserValidation);
        }
    }

    @Nested
    class Step3_ExtractUsername {
        
        @Test
        void shouldSucceed_WhenUsernameCanBeExtracted() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            setupSuccessfulMocksAfterUsernameExtraction();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            verify(mockSCMUserValidation).extractUsernameFromUrl(VALID_GITHUB_URL);
        }
        
        @Test
        void shouldFail_WhenUsernameCannotBeExtracted() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL))
                .thenThrow(new IllegalArgumentException("Could not extract username"));

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Could not extract username"));
        }
    }

    @Nested
    class Step4_ValidateUserHasNotWonPrize {
        
        @Test
        void shouldSucceed_WhenUserHasNotWonPrize() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            setupSuccessfulMocksAfterDuplicateCheck();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            verify(tokenService).hasUserAlreadyWonPrize(getCompletionKey(mockRequest));
        }
        
        @Test
        void shouldFail_WhenUserHasAlreadyWonPrize() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(true);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("You have already won your prize. Each user can only win once."));
            verify(tokenService).hasUserAlreadyWonPrize(getCompletionKey(mockRequest));
        }
    }

    @Nested
    class Step5_ValidateAccountAge {
        
        @Test
        void shouldSucceed_WhenAccountIsOldEnough() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            setupSuccessfulMocksAfterAccountAgeCheck();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            verify(mockSCMUserValidation).isAccountOldEnough(TEST_USERNAME, 30);
        }
        
        @Test
        void shouldFail_WhenAccountIsNotOldEnough() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(false);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("SCM account is not old enough (minimum 30 days required)"));
            verify(mockSCMUserValidation).isAccountOldEnough(TEST_USERNAME, 30);
        }
    }

    @Nested
    class Step6_FetchAndValidateContent {
        
        @Test
        void shouldSucceed_WhenContentIsFetchedSuccessfully() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            setupSuccessfulMocksAfterContentFetch();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            verify(mockSCMUserValidation).fetchContent(VALID_GITHUB_URL, 1024);
        }
        
        @Test
        void shouldFail_WhenContentCannotBeFetched() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024))
                .thenThrow(new RuntimeException("Network error"));

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Could not fetch content from the provided URL"));
        }

        @Test
        void shouldFail_WhenContentIsNull() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(null);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Failed to retrieve content from URL"));
        }
    }

    @Nested
    class Step7_ParseAndExtractCompletionToken {
        
        @Test
        void shouldSucceed_WhenJsonContainsCompletionToken() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            setupSuccessfulMocksAfterTokenExtraction();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
        }
        
        @Test
        void shouldFail_WhenContentIsNotValidJson() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("invalid json");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Could not parse content as JSON"));
        }
        
        @Test
        void shouldFail_WhenJsonDoesNotContainCompletionToken() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("{\"other\": \"value\"}");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("completionToken not found in content"));
        }
        
        @Test
        void shouldFail_WhenCompletionTokenIsNull() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("{\"completionToken\": null}");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("completionToken not found in content"));
        }
        
        @Test
        void shouldFail_WhenCompletionTokenIsEmpty() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("{\"completionToken\": \"\", \"completionId\": \"" + VALID_COMPLETION_ID + "\", \"currency\": \"" + VALID_CURRENCY + "\"}");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("completionToken is empty"));
        }
        
        @Test
        void shouldFail_WhenCompletionIdNotFound() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("{\"completionToken\": \"" + VALID_COMPLETION_TOKEN + "\"}");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("completionId not found in content"));
        }
        
        @Test
        void shouldFail_WhenCompletionIdIsNull() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("{\"completionToken\": \"" + VALID_COMPLETION_TOKEN + "\", \"completionId\": null, \"currency\": \"" + VALID_CURRENCY + "\"}");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("completionId not found in content"));
        }
        
        @Test
        void shouldFail_WhenCompletionIdIsEmpty() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn("{\"completionToken\": \"" + VALID_COMPLETION_TOKEN + "\", \"completionId\": \"\", \"currency\": \"" + VALID_CURRENCY + "\"}");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("completionId is empty"));
        }
    }

    @Nested
    class Step8_ValidateCompletionToken {
        
        @Test
        void shouldSucceed_WhenCompletionTokenIsValid() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
            setupSuccessfulMocksAfterTokenValidation();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            verify(tokenService).isTokenValid(VALID_COMPLETION_TOKEN);
        }
        
        @Test
        void shouldFail_WhenCompletionTokenIsInvalid() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(false);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Invalid or expired completion token"));
            verify(tokenService).isTokenValid(VALID_COMPLETION_TOKEN);
        }
    }

    @Nested
    class Step9_VerifyTokenInRedis {
        
        @Test
        void shouldSucceed_WhenTokenExistsInRedis() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
            when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
            setupSuccessfulMocksAfterRedisVerification();
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            verify(tokenService).getCompletionToken(VALID_COMPLETION_ID);
        }
        
        @Test
        void shouldFail_WhenCompletionIdDoesNotExistInRedis() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
            when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(null);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Completion token not found"));
            verify(tokenService).getCompletionToken(VALID_COMPLETION_ID);
        }
        
        
        @Test
        void shouldFail_WhenTokenMismatch() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
            when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
            when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
            when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
            when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn("different.token.value");

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Completion token mismatch"));
            verify(tokenService).getCompletionToken(VALID_COMPLETION_ID);
        }
    }

    @Nested
    class Step10_CompleteVerification {

        @Test
        void shouldSucceed_WhenVerificationIsCompleted() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            setupSuccessfulMocks();

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNotNull(response.getBody());
            String body = response.getBody();

            // Verify proof returns claimId and claimToken in the template
            assertTrue(body.contains("550e8400-e29b-41d4-a716-446655440000"));
            assertTrue(body.contains("test.claim.token"));

            // Verify proof-specific methods were called
            verify(tokenService).generateUniqueClaimId();
            verify(tokenService).generateClaimToken(anyString(), any(Date.class));
            verify(tokenService).removeCompletionToken(VALID_COMPLETION_ID);
        }
    }

    @Nested
    class GeneralErrorHandling {
        
        @Test
        void shouldHandleUnexpectedExceptions() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL))
                .thenThrow(new RuntimeException("Unexpected error"));

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("Unexpected error"));
        }

        @Test
        void shouldNotCallSubsequentSteps_WhenEarlyStepFails() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
            HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(true);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");

            VerificationException exception = assertThrows(
                VerificationException.class,
                () -> controller.proof(mockRequest, request)
            );

            assertTrue(exception.getMessage().contains("You have already won your prize. Each user can only win once."));

            // Verify subsequent methods were not called
            verify(mockSCMUserValidation, never()).isAccountOldEnough(anyString(), anyInt());
            verify(mockSCMUserValidation, never()).fetchContent(anyString(), anyInt());
            verify(tokenService, never()).isTokenValid(anyString());
            verify(tokenService, never()).getCompletionToken(anyString());
            verify(tokenService, never()).generateUniqueClaimId();
            verify(tokenService, never()).generateClaimToken(anyString(), any(Date.class));
            verify(tokenService, never()).removeCompletionToken(anyString());
        }
    }

    @Nested
    class MetaCopy {

        @Test
        void proof_copies_completion_meta_onto_the_stored_claim() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            setupSuccessfulMocks();
            // Gauntlet completion: skill metrics were recorded against completionId.
            when(tokenService.getCompletionMeta(VALID_COMPLETION_ID))
                .thenReturn(new CompletionMeta(4, 11));

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);

            assertEquals(HttpStatus.OK, response.getStatusCode());

            // The ClaimRecord persisted to Redis must carry the meta's level/messages.
            ArgumentCaptor<ClaimRecord> claimCaptor = ArgumentCaptor.forClass(ClaimRecord.class);
            verify(redisJsonService).set(anyString(), claimCaptor.capture());
            ClaimRecord stored = claimCaptor.getValue();
            assertEquals(4, stored.getMaxLevel());
            assertEquals(11, stored.getMessages());
        }

        @Test
        void proof_leaves_skill_metrics_null_when_no_completion_meta() throws Exception {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);

            setupSuccessfulMocks();
            // OWASP-ordering / legacy completion: no meta recorded.
            when(tokenService.getCompletionMeta(VALID_COMPLETION_ID)).thenReturn(null);

            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<String> response = controller.proof(mockRequest, request);

            assertEquals(HttpStatus.OK, response.getStatusCode());

            ArgumentCaptor<ClaimRecord> claimCaptor = ArgumentCaptor.forClass(ClaimRecord.class);
            verify(redisJsonService).set(anyString(), claimCaptor.capture());
            ClaimRecord stored = claimCaptor.getValue();
            assertNull(stored.getMaxLevel());
            assertNull(stored.getMessages());
        }
    }

    // Helper methods to setup successful mocks for different test scenarios

    private void setupSuccessfulMocks() throws Exception {
        when(mockSCMUserValidation.extractUsernameFromUrl(VALID_GITHUB_URL)).thenReturn(TEST_USERNAME);
        HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterUsernameExtraction() throws Exception {
        HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterDuplicateCheck() throws Exception {
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterAccountAgeCheck() throws Exception {
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterContentFetch() throws Exception {
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterTokenExtraction() throws Exception {
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterTokenValidation() throws Exception {
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);

        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }

    private void setupSuccessfulMocksAfterRedisVerification() throws Exception {
        // Mock new proof-specific methods - use valid UUID format
        when(tokenService.generateUniqueClaimId()).thenReturn("550e8400-e29b-41d4-a716-446655440000");
        when(tokenService.generateClaimToken(anyString(), any(Date.class))).thenReturn("test.claim.token");
    }
    
    private EGifterOrdersResponse createMockEGifterOrdersResponse() {
        EGifterOrdersResponse response = new EGifterOrdersResponse();
        response.setId("test-order-id");
        response.setPoNumber("TEST-456");
        
        EGifterOrdersResponse.LineItem lineItem = new EGifterOrdersResponse.LineItem();
        
        EGifterOrdersResponse.ClaimData claimData = new EGifterOrdersResponse.ClaimData();
        claimData.setId("test-claim-id");
        claimData.setClaimLink("https://test-claim-link.com");
        claimData.setClaimLinkChallengeAnswer("TEST123");
        
        lineItem.setClaimData(List.of(claimData));
        response.setLineItems(List.of(lineItem));
        
        return response;
    }
}