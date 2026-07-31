package dev.dogeared.controller;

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
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Fills the remaining PickupController gaps that PickupControllerTest doesn't
 * reach: the /api/qr 500 path (QrCodeService fails to encode) and
 * buildPickupUrl's fallback branch when the request URI isn't found inside
 * the request URL (idx < 0).
 */
@ExtendWith(MockitoExtension.class)
class PickupControllerGapTest {

    @Mock
    private TokenService tokenService;

    private PickupController controller;

    @BeforeEach
    void setUp() {
        controller = new PickupController(tokenService, new QrCodeService(), mock(EventService.class));
    }

    @Test
    void qrEndpointReturns500_whenDataExceedsQrEncodingCapacity() {
        // Comfortably beyond QR version 40's byte-mode capacity, even at low ECC,
        // so QRCodeWriter#encode throws WriterException and the controller must
        // translate that into a 500 rather than letting it propagate.
        String tooLongData = "x".repeat(5000);

        ResponseEntity<byte[]> response = controller.qr(tooLongData, 320);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    }

    @Test
    void buildPickupUrl_fallsBackToTheFullRequestUrl_whenRequestUriIsNotContainedWithinIt() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURL()).thenReturn(new StringBuffer("https://demo.example.com/something-else"));
        when(request.getRequestURI()).thenReturn("/not-present-in-url");

        String result = PickupController.buildPickupUrl(request, "abc123");

        assertEquals("https://demo.example.com/something-else/pickup?t=abc123", result);
    }
}
