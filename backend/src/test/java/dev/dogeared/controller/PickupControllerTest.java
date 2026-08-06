package dev.dogeared.controller;

import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.model.PickupResponse;
import dev.dogeared.service.EventService;
import dev.dogeared.service.QrCodeService;
import dev.dogeared.service.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PickupControllerTest {

    @Mock private TokenService tokenService;
    @Mock private HttpServletRequest request;
    @Mock private EventService eventService;

    private QrCodeService qrCodeService;
    private PickupController controller;

    @BeforeEach
    void setUp() {
        qrCodeService = new QrCodeService();
        controller = new PickupController(tokenService, qrCodeService, eventService);
        // Default request: subdomain "demo" so EventUtils.getEventName returns "demo".
        lenient().when(request.getServerName()).thenReturn("demo.example.com");
        lenient().when(request.getRequestURL()).thenReturn(new StringBuffer("https://demo.example.com/qr-display"));
        lenient().when(request.getRequestURI()).thenReturn("/qr-display");
    }

    @Test
    void qrEndpointReturnsPngForUrlData() {
        ResponseEntity<byte[]> response = controller.qr("https://demo.example.com/pickup?t=abc", 320);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.IMAGE_PNG, response.getHeaders().getContentType());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().length > 0);
        // PNG signature
        assertEquals((byte) 0x89, response.getBody()[0]);
    }

    @Test
    void qrEndpointRejectsBlankData() {
        ResponseEntity<byte[]> response = controller.qr("", 200);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void qrDisplayReturns404WhenPickupRecordMissing() {
        when(tokenService.getPickupRecord("demo", "00000000000000000000000000000001")).thenReturn(null);

        ResponseEntity<String> response = controller.qrDisplay(request, "00000000000000000000000000000001");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertTrue(response.getBody().contains("expired or is invalid"));
    }

    @Test
    void qrDisplayRendersTemplateWithPickupUrlWhenRecordPresent() {
        when(tokenService.getPickupRecord("demo", "abcdef0123456789abcdef0123456789"))
            .thenReturn(new PickupRecord("c", "t", "USD"));

        ResponseEntity<String> response = controller.qrDisplay(request, "abcdef0123456789abcdef0123456789");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("https://demo.example.com/pickup?t=abcdef0123456789abcdef0123456789"),
            "should embed absolute pickup URL: " + body);
        assertTrue(body.contains("/api/qr?size=320&amp;data="),
            "should reference QR endpoint via escaped href: " + body);
        assertEquals(StandardCharsets.UTF_8, response.getHeaders().getContentType().getCharset(),
            "qr-display must be served as text/html;charset=UTF-8");
        assertTrue(body.contains("<meta charset=\"UTF-8\">"),
            "qr-display page must declare a UTF-8 charset");
    }

    @Test
    void qrDisplayHandsMobileVisitorsStraightToThePickupPage() {
        // A phone that opens /qr-display has no second device to scan with, so the
        // page must carry the machine-readable pickup URL plus the redirect that
        // uses it. Guards the attribute and the redirect together: either one alone
        // leaves a phone staring at a QR code it can't use.
        when(tokenService.getPickupRecord("demo", "abcdef0123456789abcdef0123456789"))
            .thenReturn(new PickupRecord("c", "t", "USD"));

        ResponseEntity<String> response = controller.qrDisplay(request, "abcdef0123456789abcdef0123456789");

        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("data-pickup-url=\"https://demo.example.com/pickup?t=abcdef0123456789abcdef0123456789\""),
            "the pickup URL must be readable by the redirect script: " + body);
        assertTrue(body.contains("window.location.replace(parsed.pathname + parsed.search)"),
            "mobile visitors must be replaced onto the same-origin pickup path, not pushed: " + body);
    }

    @Test
    void pickupPageReturns404WhenRecordMissing() {
        when(tokenService.getPickupRecord("demo", "0000000000000000000000000000000a")).thenReturn(null);

        ResponseEntity<String> response = controller.pickupPage(request, "0000000000000000000000000000000a");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void pickupPageRendersWhenRecordPresent() {
        when(tokenService.getPickupRecord("demo", "11111111111111111111111111111111"))
            .thenReturn(new PickupRecord("c", "t", null));

        ResponseEntity<String> response = controller.pickupPage(request, "11111111111111111111111111111111");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String body = response.getBody();
        assertNotNull(body);
        assertTrue(body.contains("Claim Your Prize"));
        // The completion JSON is fetched client-side, never rendered into HTML source.
        assertTrue(!body.contains("\"completionId\":\"c\""),
            "completion token must not appear in server-rendered HTML source");
        assertEquals(StandardCharsets.UTF_8, response.getHeaders().getContentType().getCharset(),
            "pickup page must be served as text/html;charset=UTF-8");
        assertTrue(body.contains("<meta charset=\"UTF-8\">"),
            "pickup page must declare a UTF-8 charset");
    }

    @Test
    void pickupDataReturnsCompletionFieldsWithNullClaimWhenProofNotSubmitted() {
        PickupRecord record = new PickupRecord("comp", "jwt", "EUR");
        when(tokenService.getPickupRecord("demo", "22222222222222222222222222222222")).thenReturn(record);
        when(tokenService.getPickupClaimRef("demo", "comp")).thenReturn(null);

        ResponseEntity<PickupResponse> response = controller.pickupData(request, "22222222222222222222222222222222");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        PickupResponse body = response.getBody();
        assertNotNull(body);
        assertEquals("comp", body.completionId());
        assertEquals("jwt", body.completionToken());
        assertEquals("EUR", body.currency());
        // claimId/claimToken stay null so the page keeps step 4 hidden until
        // the player completes /api/proof.
        org.junit.jupiter.api.Assertions.assertNull(body.claimId());
        org.junit.jupiter.api.Assertions.assertNull(body.claimToken());
    }

    @Test
    void pickupDataJoinsClaimRefWhenProofAlreadySubmitted() {
        PickupRecord record = new PickupRecord("comp", "jwt", "EUR");
        when(tokenService.getPickupRecord("demo", "22222222222222222222222222222222")).thenReturn(record);
        when(tokenService.getPickupClaimRef("demo", "comp"))
            .thenReturn(new PickupClaimRef("claim-uuid", "claim-jwt", null));

        ResponseEntity<PickupResponse> response = controller.pickupData(request, "22222222222222222222222222222222");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        PickupResponse body = response.getBody();
        assertNotNull(body);
        // Server-side join: the pickup response carries the claim fields so
        // the page can auto-show step 4 without persisting anything locally.
        assertEquals("claim-uuid", body.claimId());
        assertEquals("claim-jwt", body.claimToken());
        // No claim yet → claimResponse is null and the page leaves the
        // Claim Prize button active.
        org.junit.jupiter.api.Assertions.assertNull(body.claimResponse());
    }

    @Test
    void pickupDataSurfacesClaimResponseWhenPrizeAlreadyRedeemed() {
        PickupRecord record = new PickupRecord("comp", "jwt", "EUR");
        when(tokenService.getPickupRecord("demo", "22222222222222222222222222222222")).thenReturn(record);
        when(tokenService.getPickupClaimRef("demo", "comp"))
            .thenReturn(new PickupClaimRef("claim-uuid", "claim-jwt", "Your gift card claim link: ..."));

        ResponseEntity<PickupResponse> response = controller.pickupData(request, "22222222222222222222222222222222");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        PickupResponse body = response.getBody();
        assertNotNull(body);
        // Both fields populated → the page locks step 4 and re-shows the
        // gift card link so a returning player can still redeem.
        assertEquals("claim-uuid", body.claimId());
        assertEquals("Your gift card claim link: ...", body.claimResponse());
    }

    // --- autoClaim: claim for the player once proof is in and the window is open ---

    private static final String TOKEN = "22222222222222222222222222222222";

    /** An event with one currency whose claim window spans now. */
    private EventDetails eventWithOpenWindow() {
        EventDetails event = new EventDetails();
        EventDetails.CurrencyDetails eur = new EventDetails.CurrencyDetails();
        eur.setClaimStartDate(Instant.now().minusSeconds(3600));
        eur.setClaimEndDate(Instant.now().plusSeconds(3600));
        event.setCurrencies(new java.util.LinkedHashMap<>(Map.of("EUR", eur)));
        return event;
    }

    /** Proof is in and unclaimed — the state in which autoClaim is decided. */
    private void givenProofSubmitted() {
        lenient().when(tokenService.getPickupRecord("demo", TOKEN))
            .thenReturn(new PickupRecord("comp", "jwt", "EUR"));
        lenient().when(tokenService.getPickupClaimRef("demo", "comp"))
            .thenReturn(new PickupClaimRef("claim-uuid", "claim-jwt", null));
        lenient().when(tokenService.getClaimRecord("demo", "claim-uuid")).thenReturn(
            new ClaimRecord("claim-uuid", Instant.now().toString(), "claim-jwt", "EUR",
                "https://github.com/u/r"));
    }

    private boolean autoClaimFor(String token) {
        PickupResponse body = controller.pickupData(request, token).getBody();
        assertNotNull(body);
        return body.autoClaim();
    }

    @Test
    void autoClaim_isTrueWhenProofIsInAndTheWindowIsOpen() {
        givenProofSubmitted();
        when(eventService.getEventDetails("demo")).thenReturn(eventWithOpenWindow());

        assertTrue(autoClaimFor(TOKEN));
    }

    /**
     * Not gated on public-machine mode. The pickup wizard always runs on the player's own device —
     * a kiosk hands off by QR, a personal device opens the link directly — so the tap is redundant
     * either way. Both modes are asserted so re-adding a mode gate is a visible change.
     */
    @Test
    void autoClaim_isTrueInEitherMachineMode() {
        givenProofSubmitted();
        EventDetails personalDevice = eventWithOpenWindow();
        personalDevice.setPublicMachineMode(false);
        when(eventService.getEventDetails("demo")).thenReturn(personalDevice);
        assertTrue(autoClaimFor(TOKEN), "personal-device event should still auto-claim");

        EventDetails kiosk = eventWithOpenWindow();
        kiosk.setPublicMachineMode(true);
        when(eventService.getEventDetails("demo")).thenReturn(kiosk);
        assertTrue(autoClaimFor(TOKEN), "public-machine event should auto-claim");
    }

    @Test
    void autoClaim_isFalseBeforeTheWindowOpens() {
        givenProofSubmitted();
        EventDetails event = eventWithOpenWindow();
        event.getCurrencies().get("EUR").setClaimStartDate(Instant.now().plusSeconds(3600));
        when(eventService.getEventDetails("demo")).thenReturn(event);

        assertFalse(autoClaimFor(TOKEN));
    }

    @Test
    void autoClaim_isFalseAfterTheWindowCloses() {
        givenProofSubmitted();
        EventDetails event = eventWithOpenWindow();
        event.getCurrencies().get("EUR").setClaimEndDate(Instant.now().minusSeconds(1));
        when(eventService.getEventDetails("demo")).thenReturn(event);

        assertFalse(autoClaimFor(TOKEN));
    }

    /** The window is per currency: the claim's own currency decides, not just any open one. */
    @Test
    void autoClaim_readsTheWindowOfTheClaimsCurrency_notAnotherCurrencys() {
        givenProofSubmitted();   // claim record is in EUR
        EventDetails event = eventWithOpenWindow();
        event.getCurrencies().get("EUR").setClaimEndDate(Instant.now().minusSeconds(1));  // EUR shut
        EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();            // USD open
        usd.setClaimStartDate(Instant.now().minusSeconds(3600));
        usd.setClaimEndDate(Instant.now().plusSeconds(3600));
        event.getCurrencies().put("USD", usd);
        when(eventService.getEventDetails("demo")).thenReturn(event);

        assertFalse(autoClaimFor(TOKEN));
    }

    @Test
    void autoClaim_isFalseBeforeProofHasBeenSubmitted() {
        when(tokenService.getPickupRecord("demo", TOKEN))
            .thenReturn(new PickupRecord("comp", "jwt", "EUR"));
        when(tokenService.getPickupClaimRef("demo", "comp")).thenReturn(null);

        // Nothing to claim yet, so the event is never even consulted.
        assertFalse(autoClaimFor(TOKEN));
        verify(eventService, never()).getEventDetails(anyString());
    }

    @Test
    void autoClaim_isFalseWhenThePrizeHasAlreadyBeenRedeemed() {
        when(tokenService.getPickupRecord("demo", TOKEN))
            .thenReturn(new PickupRecord("comp", "jwt", "EUR"));
        when(tokenService.getPickupClaimRef("demo", "comp"))
            .thenReturn(new PickupClaimRef("claim-uuid", "claim-jwt", "Link: https://egifter/x"));

        // Re-claiming would just hit the already-won guard; the page re-shows the link instead.
        assertFalse(autoClaimFor(TOKEN));
        verify(eventService, never()).getEventDetails(anyString());
    }

    @Test
    void autoClaim_isFalseWhenTheClaimsCurrencyHasNoWindowConfigured() {
        givenProofSubmitted();
        EventDetails event = eventWithOpenWindow();
        event.getCurrencies().get("EUR").setClaimEndDate(null);
        when(eventService.getEventDetails("demo")).thenReturn(event);

        assertFalse(autoClaimFor(TOKEN));
    }

    @Test
    void autoClaim_isFalseWhenTheClaimRecordIsGone() {
        givenProofSubmitted();
        when(tokenService.getClaimRecord("demo", "claim-uuid")).thenReturn(null);
        when(eventService.getEventDetails("demo")).thenReturn(eventWithOpenWindow());

        assertFalse(autoClaimFor(TOKEN));
    }

    /** A GET must still serve the page even if the event can't be resolved — fail closed, not loud. */
    @Test
    void autoClaim_isFalseAndThePageStillLoads_whenTheEventLookupThrows() {
        givenProofSubmitted();
        when(eventService.getEventDetails("demo"))
            .thenThrow(new InvalidEventException("no event details found for event: demo"));

        ResponseEntity<PickupResponse> response = controller.pickupData(request, TOKEN);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertFalse(response.getBody().autoClaim());
        assertEquals("claim-uuid", response.getBody().claimId());   // manual flow intact
    }

    @Test
    void rejectsMalformedTokensWithoutHittingRedis() {
        // XSS/SQLi-style payloads or anything that isn't 32 hex chars should
        // be rejected before tokenService is ever consulted.
        String[] bad = {
            "<script>alert(1)</script>",
            "../../etc/passwd",
            "00000000000000000000000000000001 OR 1=1",
            "short",
            "GGGGGGGGGGGGGGGGGGGGGGGGGGGGGGGG"
        };
        for (String t : bad) {
            ResponseEntity<String> qr = controller.qrDisplay(request, t);
            assertEquals(HttpStatus.NOT_FOUND, qr.getStatusCode(),
                "qrDisplay should reject malformed token: " + t);
            ResponseEntity<String> page = controller.pickupPage(request, t);
            assertEquals(HttpStatus.NOT_FOUND, page.getStatusCode(),
                "pickupPage should reject malformed token: " + t);
            assertThrows(VerificationException.class, () -> controller.pickupData(request, t),
                "pickupData should reject malformed token: " + t);
        }
    }

    @Test
    void pickupDataThrowsWhenMissing() {
        when(tokenService.getPickupRecord("demo", "0000000000000000000000000000000a")).thenReturn(null);

        VerificationException ex = assertThrows(
            VerificationException.class,
            () -> controller.pickupData(request, "0000000000000000000000000000000a")
        );
        assertTrue(ex.getMessage().contains("expired"));
    }
}
