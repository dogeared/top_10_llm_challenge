package dev.dogeared.controller;

import tools.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.RedisJsonService;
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
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Top10Controller.getLeaderboard() has real coverage only via a full
 * @SpringBootTest (Top10ControllerIntegrationTest, one happy-path case). This
 * exercises its branches directly with mocked collaborators, matching the
 * Mockito-only style used by Top10ControllerClaimTest/Top10ControllerProofTest:
 * placeholder rows, level/messages formatting, the QR-code toggle, the
 * refresh-interval script, and both exception-handling paths.
 */
@ExtendWith(MockitoExtension.class)
class Top10ControllerLeaderboardTest {

    @Mock
    private TokenService tokenService;

    @Mock
    private EGifterService egifterService;

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Application applicationConfig;

    @Mock
    private ConfigProperties.RoboHash roboHash;

    @Mock
    private EventService eventService;

    @Mock
    private RedisJsonService redisJsonService;

    private ObjectMapper objectMapper;
    private Top10Controller controller;
    private HttpServletRequest mockRequest;

    private static final String EVENT_NAME = "test-event";

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();

        controller = new Top10Controller(
            tokenService, egifterService, configProperties,
            eventService, objectMapper, redisJsonService, mock(TranscriptService.class)
        );

        lenient().when(configProperties.getApplication()).thenReturn(applicationConfig);
        lenient().when(applicationConfig.getNumLeaderboard()).thenReturn(3);
        lenient().when(configProperties.getRoboHash()).thenReturn(roboHash);
        lenient().when(roboHash.getBaseUrl()).thenReturn("https://robohash.example.com");
        lenient().when(roboHash.getSet()).thenReturn("set1");
        lenient().when(roboHash.getBgset()).thenReturn("bg1");
        lenient().when(roboHash.getSize()).thenReturn("200x200");

        mockRequest = mock(HttpServletRequest.class);
        lenient().when(mockRequest.getServerName()).thenReturn(EVENT_NAME + ".example.com");
        lenient().when(mockRequest.getRequestURL())
            .thenReturn(new StringBuffer("https://" + EVENT_NAME + ".example.com/leaderboard"));
        lenient().when(mockRequest.getRequestURI()).thenReturn("/leaderboard");
    }

    private EventDetails baseEventDetails() {
        EventDetails eventDetails = new EventDetails(
            100, 40,
            Instant.now().minus(7, ChronoUnit.DAYS),
            Instant.now().plus(7, ChronoUnit.DAYS),
            "America/New_York"
        );
        eventDetails.setLeaderboardQrCode(true);
        eventDetails.setLeaderboardRefresh(20);
        return eventDetails;
    }

    private ClaimRecord claimRecord(String claimId, Integer maxLevel, Integer messages) {
        ClaimRecord record = new ClaimRecord(
            claimId, Instant.now().toString(), "tok-" + claimId, "USD", "https://github.com/x/" + claimId
        );
        record.setMaxLevel(maxLevel);
        record.setMessages(messages);
        return record;
    }

    @Test
    void showsLevelAndMessages_whenClaimRecordHasSkillMetrics() {
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(baseEventDetails());
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(
            List.of(claimRecord("550e8400-e29b-41d4-a716-446655440000", 4, 12))
        );

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("L4"), "expected level text in body: " + body);
        assertTrue(body.contains("12 msg"), "expected messages text in body: " + body);
    }

    @Test
    void showsPlaceholderDash_whenClaimRecordHasNoSkillMetrics() {
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(baseEventDetails());
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(
            List.of(claimRecord("550e8400-e29b-41d4-a716-446655440001", null, null))
        );

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("&mdash;"));
    }

    @Test
    void fillsRemainingRows_withPlaceholderWinners_whenFewerClaimsThanConfigured() {
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(baseEventDetails());
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(
            List.of(claimRecord("550e8400-e29b-41d4-a716-446655440002", 1, 5))
        );

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        String body = response.getBody();
        assertNotNull(body);
        // numLeaderboard=3, only 1 real claim -> 2 placeholder rows.
        assertTrue(body.contains("No winner yet - 2"), "expected placeholder row 2: " + body);
        assertTrue(body.contains("No winner yet - 3"), "expected placeholder row 3: " + body);
    }

    @Test
    void hidesQrCodeBlock_whenEventConfiguresLeaderboardQrCodeFalse() {
        EventDetails eventDetails = baseEventDetails();
        eventDetails.setLeaderboardQrCode(false);
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(eventDetails);
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(List.of());

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertFalse(response.getBody().contains("class=\"qr-code\""),
            "qr-code block should be stripped when leaderboardQrCode=false");
    }

    @Test
    void showsQrCodeBlock_whenEventConfiguresLeaderboardQrCodeTrue() {
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(baseEventDetails());
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(List.of());

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertTrue(response.getBody().contains("class=\"qr-code\""));
    }

    @Test
    void includesRefreshScript_whenRefreshIntervalConfiguredPositive() {
        EventDetails eventDetails = baseEventDetails();
        eventDetails.setLeaderboardRefresh(45);
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(eventDetails);
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(List.of());

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertTrue(response.getBody().contains("window.__lbRefreshSeconds=45;"));
    }

    @Test
    void omitsRefreshScript_whenRefreshIntervalIsZero() {
        EventDetails eventDetails = baseEventDetails();
        eventDetails.setLeaderboardRefresh(0);
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(eventDetails);
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(List.of());

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        // The template's own client-side script always references
        // "window.__lbRefreshSeconds" (to read it); only the injected
        // assignment ("window.__lbRefreshSeconds=...;") is conditional, so
        // check for the assignment specifically rather than the bare name.
        assertFalse(response.getBody().contains("window.__lbRefreshSeconds="));
    }

    @Test
    void propagatesInvalidEventException_ratherThanSwallowingIt() {
        when(eventService.getEventDetails(EVENT_NAME))
            .thenThrow(new InvalidEventException("no event details found for event: " + EVENT_NAME));

        assertThrows(InvalidEventException.class, () -> controller.getLeaderboard(mockRequest));
    }

    @Test
    void returnsFallbackHtml_onUnexpectedException() {
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(baseEventDetails());
        when(tokenService.getClaimsByPattern(anyString(), anyInt()))
            .thenThrow(new RuntimeException("redis exploded"));

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("No completions found."));
    }

    @Test
    void zeroPrizeEvent_leaderboardHeaderShowsDatesOnly() {
        EventDetails ev = baseEventDetails();
        ev.setMaxPrizes(0);
        ev.setClaimedPrizes(0);
        when(eventService.getEventDetails(EVENT_NAME)).thenReturn(ev);
        when(tokenService.getClaimsByPattern(anyString(), anyInt())).thenReturn(List.of());

        String body = controller.getLeaderboard(mockRequest).getBody();

        assertNotNull(body);
        assertTrue(body.contains("Start:"));
        assertFalse(body.contains("Prizes"), "no prize totals on a zero-prize event: " + body);
    }

    @Test
    void zeroPrizeEvent_proofIsRejected() {
        EventDetails ev = baseEventDetails();
        ev.setMaxPrizes(0);
        ev.setClaimedPrizes(0);
        when(eventService.getValidatedEventDetails(mockRequest)).thenReturn(ev);

        assertThrows(dev.dogeared.exception.VerificationException.class,
            () -> controller.proof(mockRequest, new dev.dogeared.model.CompleteSubmissionRequest()));
    }
}
