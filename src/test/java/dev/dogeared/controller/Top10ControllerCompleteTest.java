package dev.dogeared.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
class Top10ControllerCompleteTest {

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

    private ObjectMapper objectMapper;

    private Top10Controller controller;
    
    private static final String VALID_GITHUB_URL = "https://github.com/testuser/test-repo/blob/main/completion.json";
    private static final String VALID_COMPLETION_TOKEN = "valid.jwt.token";
    // needs to be a valid UUID
    private static final String VALID_COMPLETION_ID = "420ac093-ee7a-479b-8f67-6643322e5a8e";
    private static final String TEST_USERNAME = "testuser";
    private static final String VALID_CURRENCY = "USD";
    private static final String VALID_JSON_CONTENT = "{\"completionToken\": \"" + VALID_COMPLETION_TOKEN + "\", \"completionId\": \"" + VALID_COMPLETION_ID + "\", \"currency\": \"" + VALID_CURRENCY + "\"}";

    @Mock
    private ConfigProperties.Application.KeyStorePrefixes keyStorePrefixes;

    // Helper method to generate completion key for tests
    private String getCompletionKey(HttpServletRequest request) {
        String completePrefix = keyStorePrefixes != null && keyStorePrefixes.getComplete() != null
            ? keyStorePrefixes.getComplete()
            : "test-complete";
        return EventUtils.getCompletionKey(request, completePrefix, "GITHUB", TEST_USERNAME);
    }

    @BeforeEach
    void setUp() {
        // Initialize real ObjectMapper for JSON parsing
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();

        // Setup mock configuration for constructor
        lenient().when(configProperties.getApplication()).thenReturn(applicationConfig);
        lenient().when(applicationConfig.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getChallenge()).thenReturn(challenge);
        lenient().when(challenge.getExpiration()).thenReturn(300000L); // 5 minutes

        // Setup key store prefixes (only when needed by specific tests)
        lenient().when(applicationConfig.getKeyStorePrefixes()).thenReturn(keyStorePrefixes);
        lenient().when(keyStorePrefixes.getComplete()).thenReturn("complete");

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
        controller = new Top10Controller(tokenService, egifterService, configProperties, challengeCache, mockEventService, objectMapper);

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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
        }
        
        @Test
        void shouldFail_WhenUrlIsNull() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(null);
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("URL is required"), response.getBody().get("messages"));
        }
        
        @Test
        void shouldFail_WhenUrlIsEmpty() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl("");
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("URL is required"), response.getBody().get("messages"));
        }
        
        @Test
        void shouldFail_WhenUrlIsWhitespace() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl("   ");
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("URL is required"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
        }
        
        @Test
        void shouldFail_WhenSCMProviderIsUnsupported() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl("https://example.com/not-supported");
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Unsupported SCM provider"));
        }
        
        @Test
        void shouldFail_WhenSCMServiceIsUnavailable() {
            CompleteSubmissionRequest request = new CompleteSubmissionRequest();
            request.setVerifyUrl(VALID_GITHUB_URL);
            
            // Remove the mock service to simulate unavailability
            SCMUserValidation.instances.remove(SCMUserValidation.SupportedSCM.GITHUB);
            
            HttpServletRequest mockRequest = mock(HttpServletRequest.class);
            lenient().when(mockRequest.getServerName()).thenReturn("test-event.example.com");
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Unsupported SCM provider"));
            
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Failed to process URL"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("You have already won your prize. Each user can only win once."), 
                        response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("SCM account is not old enough (minimum 30 days required)"), 
                        response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Failed to process URL"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Failed to retrieve content from URL"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Failed to parse content as JSON"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("completionToken not found in content"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("completionToken not found in content"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("completionToken is empty"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("completionId not found in content"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("completionId not found in content"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("completionId is empty"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("Invalid or expired completion token"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("Completion token not found"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            assertEquals(List.of("Completion token mismatch"), response.getBody().get("messages"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertEquals("URL verification successful!", messages.get(0));
            assertEquals(VALID_COMPLETION_ID, response.getBody().get("completionId"));
            
            // Verify all the completion steps were called
            verify(tokenService).storePrizeCompletion(eq(getCompletionKey(mockRequest)), eq(VALID_GITHUB_URL), eq(VALID_COMPLETION_ID), any(EGifterOrdersResponse.class));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            List<String> messages = (List<String>) response.getBody().get("messages");
            assertTrue(messages.get(0).contains("Failed to process URL"));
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
            ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);
            
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse((Boolean) response.getBody().get("success"));
            
            // Verify subsequent methods were not called
            verify(mockSCMUserValidation, never()).isAccountOldEnough(anyString(), anyInt());
            verify(mockSCMUserValidation, never()).fetchContent(anyString(), anyInt());
            verify(tokenService, never()).isTokenValid(anyString());
            verify(tokenService, never()).getCompletionToken(anyString());
            verify(tokenService, never()).storePrizeCompletion(anyString(), anyString(), anyString(), any(EGifterOrdersResponse.class));
            verify(tokenService, never()).removeCompletionToken(anyString());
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
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterUsernameExtraction() throws Exception {
        HttpServletRequest tempMockRequest = mock(HttpServletRequest.class);
        lenient().when(tempMockRequest.getServerName()).thenReturn("test-event.example.com");
        lenient().when(tokenService.hasUserAlreadyWonPrize(getCompletionKey(tempMockRequest))).thenReturn(false);
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterDuplicateCheck() throws Exception {
        when(mockSCMUserValidation.isAccountOldEnough(TEST_USERNAME, 30)).thenReturn(true);
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterAccountAgeCheck() throws Exception {
        when(mockSCMUserValidation.fetchContent(VALID_GITHUB_URL, 1024)).thenReturn(VALID_JSON_CONTENT);
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterContentFetch() throws Exception {
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterTokenExtraction() throws Exception {
        when(tokenService.isTokenValid(VALID_COMPLETION_TOKEN)).thenReturn(true);
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterTokenValidation() throws Exception {
        when(tokenService.getCompletionToken(VALID_COMPLETION_ID)).thenReturn(VALID_COMPLETION_TOKEN);
        
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
    }

    private void setupSuccessfulMocksAfterRedisVerification() throws Exception {
        // Mock EGifter service response
        EGifterOrdersResponse mockResponse = createMockEGifterOrdersResponse();
        when(egifterService.createOrder(any())).thenReturn(mockResponse);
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