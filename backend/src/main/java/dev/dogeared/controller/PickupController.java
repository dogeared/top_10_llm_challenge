package dev.dogeared.controller;

import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.model.PickupResponse;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.PrizeClaimWindows;
import dev.dogeared.service.QrCodeService;
import dev.dogeared.service.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.io.InputStream;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Public-machine completion handoff.
 *
 * Flow:
 *   1. Public machine completes a challenge with publicMachineMode=true.
 *   2. The challenge controller generates a pickup token and stores the
 *      completion JSON in Redis (pickup:<event>:<token>), then returns the
 *      pickup URL to the public machine instead of the raw completion token.
 *   3. The public machine shows a QR code at /qr-display?t=<token>.
 *   4. The player scans, /pickup?t=<token> renders on their phone with the
 *      completion JSON, SCM repo helpers, and an inline /api/proof form.
 */
@RestController
public class PickupController {

    // Strict allow-list for pickup tokens — TokenService.generatePickupToken
    // emits 32 lowercase hex chars (UUID v4 with dashes removed). Anything else
    // is treated as a bad request before it can flow into URLs, HTML, or Redis
    // lookups, removing the XSS / injection surface from /qr-display and /pickup.
    private static final Pattern PICKUP_TOKEN_PATTERN = Pattern.compile("^[a-f0-9]{32}$");

    private final TokenService tokenService;
    private final QrCodeService qrCodeService;
    private final EventService eventService;

    private final String qrDisplayTemplate;
    private final String pickupPageTemplate;

    private final Logger log = LoggerFactory.getLogger(PickupController.class);

    public PickupController(TokenService tokenService, QrCodeService qrCodeService,
                            EventService eventService) {
        this.tokenService = tokenService;
        this.qrCodeService = qrCodeService;
        this.eventService = eventService;
        this.qrDisplayTemplate = loadTemplate("templates/qr-display.html");
        this.pickupPageTemplate = loadTemplate("templates/pickup.html");
    }

    private String loadTemplate(String path) {
        InputStream is = getClass().getClassLoader().getResourceAsStream(path);
        if (is == null) {
            throw new IllegalStateException("Template not found: " + path);
        }
        try {
            return new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load template: " + path, e);
        }
    }

    /**
     * Returns a PNG QR code encoding `data`. Caller is expected to pass a URL
     * (the /pickup?t=<token> handoff link) but no scheme validation is done —
     * the encoder just renders whatever text it's given.
     */
    @GetMapping(value = "/api/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(
        @RequestParam("data") String data,
        @RequestParam(value = "size", required = false, defaultValue = "320") int size
    ) {
        if (data == null || data.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        try {
            byte[] png = qrCodeService.generatePng(data, size);
            return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
        } catch (Exception e) {
            log.error("Failed to generate QR code for data length={} size={}", data.length(), size, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Public-machine landing page rendered in place of the raw completion JSON.
     * Shows a QR code that encodes the absolute /pickup?t=<token> URL on the
     * same host so the player scans and continues on their phone.
     */
    @GetMapping(value = "/qr-display", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> qrDisplay(
        HttpServletRequest request,
        @RequestParam("t") String token
    ) {
        if (!isValidPickupToken(token)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .body(notFoundHtml("This pickup link has expired or is invalid."));
        }
        String eventName = EventUtils.getEventName(request);
        if (tokenService.getPickupRecord(eventName, token) == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .body(notFoundHtml("This pickup link has expired or is invalid."));
        }

        // token has already been validated against PICKUP_TOKEN_PATTERN so it
        // cannot contain markup, but HtmlUtils.htmlEscape stays as a belt-and-
        // braces step in case the validator is ever loosened.
        String pickupUrl = buildPickupUrl(request, token);
        String qrSrc = "/api/qr?size=320&data="
            + java.net.URLEncoder.encode(pickupUrl, java.nio.charset.StandardCharsets.UTF_8);
        String html = qrDisplayTemplate
            .replace("{{QR_SRC}}", HtmlUtils.htmlEscape(qrSrc))
            .replace("{{PICKUP_URL}}", HtmlUtils.htmlEscape(pickupUrl));
        return ResponseEntity.ok().contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8)).body(html);
    }

    /**
     * Mobile landing page reached by scanning the QR code. Renders the
     * completion JSON, GitHub/GitLab repo helpers, and an inline form that
     * posts the player's raw-file URL to /api/proof.
     */
    @GetMapping(value = "/pickup", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> pickupPage(
        HttpServletRequest request,
        @RequestParam("t") String token
    ) {
        if (!isValidPickupToken(token)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .body(notFoundHtml("This pickup link has expired or is invalid."));
        }
        String eventName = EventUtils.getEventName(request);
        PickupRecord record = tokenService.getPickupRecord(eventName, token);
        if (record == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .body(notFoundHtml("This pickup link has expired or is invalid. Try the challenge again on the original machine."));
        }
        // pickupPageTemplate is fully static — the token never appears in the
        // server-rendered HTML. The page reads /api/pickup at runtime, which
        // returns the JSON the player needs.
        return ResponseEntity.ok()
            .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
            .body(pickupPageTemplate);
    }

    /**
     * JSON read of the pickup record. Called by the /pickup page JS once the
     * page loads so the completion token never appears in server-rendered HTML
     * source — it lives only in the page's runtime DOM.
     */
    @GetMapping(value = "/api/pickup", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PickupResponse> pickupData(
        HttpServletRequest request,
        @RequestParam("t") String token
    ) {
        if (!isValidPickupToken(token)) {
            throw new VerificationException("Pickup link has expired or is invalid");
        }
        String eventName = EventUtils.getEventName(request);
        PickupRecord record = tokenService.getPickupRecord(eventName, token);
        if (record == null) {
            throw new VerificationException("Pickup link has expired or is invalid");
        }
        // Join in the claim reference if /api/proof has already been called
        // for this completion. The page uses this to auto-show step 4 on
        // revisit without persisting anything client-side. claimResponse is
        // populated only after /api/claim succeeds — when present, the page
        // re-renders the gift card link and locks the Claim button.
        PickupClaimRef ref = tokenService.getPickupClaimRef(eventName, record.completionId());
        String claimId = ref == null ? null : ref.claimId();
        String claimToken = ref == null ? null : ref.claimToken();
        String claimResponse = ref == null ? null : ref.claimResponse();
        return ResponseEntity.ok(new PickupResponse(
            record.completionId(), record.completionToken(), record.currency(),
            claimId, claimToken, claimResponse,
            shouldAutoClaim(eventName, claimId, claimResponse)
        ));
    }

    /**
     * Whether the page should claim for the player rather than waiting for a tap.
     *
     * <p>Once proof is in and the window for this claim's currency is open, the "Claim Prize" tap
     * adds a step without adding a decision — there is nothing to choose and the window is either
     * open or it isn't. So claim and go straight to the gift-card link. This applies in every mode,
     * not just public-machine events: the pickup wizard always runs on the player's own device (a
     * kiosk hands off by QR, a personal device opens the link directly), so the situation is the
     * same either way.
     *
     * <p>Deliberately false when the window is shut, rather than letting the page fire and surface
     * the rejection: outside the window a claim cannot succeed, and the manual button already
     * explains that in the player's own timezone when they tap it.
     *
     * <p>Fails closed. This runs on a GET, so it must never be the reason the page won't load — any
     * problem resolving the event or the claim just leaves the player the manual button.
     */
    private boolean shouldAutoClaim(String eventName, String claimId, String claimResponse) {
        if (claimId == null || claimResponse != null) {
            return false;   // proof not submitted yet, or already redeemed
        }
        try {
            EventDetails event = eventService.getEventDetails(eventName);
            ClaimRecord claim = tokenService.getClaimRecord(eventName, claimId);
            if (claim == null) {
                return false;
            }
            PrizeClaimWindows.Window window =
                PrizeClaimWindows.forCurrency(event, claim.getCurrency());
            if (!window.isConfigured()) {
                return false;
            }
            Instant now = Instant.now();
            return !now.isBefore(window.start()) && !now.isAfter(window.end());
        } catch (RuntimeException e) {
            log.warn("Could not decide auto-claim for event {} claim {}; leaving the manual button",
                eventName, claimId, e);
            return false;
        }
    }

    static String buildPickupUrl(HttpServletRequest request, String token) {
        StringBuffer url = request.getRequestURL();
        // requestURL ends in /qr-display; swap to /pickup on the same scheme+host.
        int idx = url.lastIndexOf(request.getRequestURI());
        String base = idx >= 0 ? url.substring(0, idx) : url.toString();
        return base + "/pickup?t=" + token;
    }

    static boolean isValidPickupToken(String token) {
        return token != null && PICKUP_TOKEN_PATTERN.matcher(token).matches();
    }

    private static String notFoundHtml(String message) {
        return "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
            + "<title>Pickup link not found</title></head>"
            + "<body style=\"font-family:-apple-system,Segoe UI,Roboto,sans-serif;padding:24px;\">"
            + "<h1>Pickup link not found</h1><p>" + HtmlUtils.htmlEscape(message) + "</p>"
            + "</body></html>";
    }
}
