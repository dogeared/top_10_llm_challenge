package dev.dogeared.controller;

import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.model.PickupResponse;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PickupControllerTest {

    @Mock private TokenService tokenService;
    @Mock private HttpServletRequest request;

    private QrCodeService qrCodeService;
    private PickupController controller;

    @BeforeEach
    void setUp() {
        qrCodeService = new QrCodeService();
        controller = new PickupController(tokenService, qrCodeService);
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
