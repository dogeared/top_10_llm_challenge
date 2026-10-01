package dev.dogeared.challenge.owaspordering;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.DateFormatter;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.PrizeClaimWindows;
import dev.dogeared.service.TokenService;
import dev.dogeared.service.WebClientUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

@RestController
public class OwaspOrderingController {

    // Per-challenge opening line for the shared complete.tmplt.txt body. Held
    // here (not in the template file) so each challenge owns its framing — the
    // template itself only carries the redemption surface (id, token, JSON,
    // currencies, proof step) shared with the chatbot challenge.
    private static final String COMPLETE_FIRST_LINE =
        "Congrats! You have successfully ordered the OWASP Top 10 for LLMs";

    private final TokenService tokenService;
    private final ConfigProperties configProperties;
    private final ChallengeCache challengeCache;
    private final EventService eventService;

    private final String instructionsTemplate;
    private final String completeTemplate;
    private final String completePublicTemplate;
    private final String incompleteTemplate;

    private final Logger log = LoggerFactory.getLogger(OwaspOrderingController.class);

    public OwaspOrderingController(
        TokenService tokenService,
        ConfigProperties configProperties,
        ChallengeCache challengeCache,
        EventService eventService
    ) {
        this.tokenService = tokenService;
        this.configProperties = configProperties;
        this.challengeCache = challengeCache;
        this.eventService = eventService;

        this.instructionsTemplate = loadTemplate("templates/instructions.tmplt.txt");
        this.completeTemplate = loadTemplate("templates/complete.tmplt.txt");
        this.completePublicTemplate = loadTemplate("templates/complete-public.tmplt.txt");
        this.incompleteTemplate = loadTemplate("templates/incomplete.tmplt.txt");
    }

    private String loadTemplate(String path) {
        InputStream is = getClass().getClassLoader().getResourceAsStream(path);
        if (is == null) {
            throw new IllegalStateException("Template not found: " + path);
        }
        try {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load template: " + path, e);
        }
    }

    @GetMapping("/")
    public ResponseEntity<String> getInstructions(HttpServletRequest request) {
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);
        String formattedStartDate =
                DateFormatter.formatInstant(eventDetails.getStartDate(), eventDetails.getTimezone());
        String formattedEndDate =
                DateFormatter.formatInstant(eventDetails.getEndDate(), eventDetails.getTimezone());

        // A zero-prize event is played for fun: no prize counts and no region eligibility note.
        String prizeInfo = "";
        String prizeRegionsNote = "";
        if (!eventDetails.isPrizeless()) {
            int prizesLeft = eventDetails.getMaxPrizes() - eventDetails.getClaimedPrizes();
            prizeInfo = "\n" +
                    "The challenge has a total of " + eventDetails.getMaxPrizes() + " prizes. " +
                    eventDetails.getClaimedPrizes() + " prizes have been claimed. " +
                    "There " + ((prizesLeft == 1) ? "is " : "are ") + prizesLeft +
                    " prize" + ((prizesLeft == 1) ? " " : "s ") + "remaining.\n";
            prizeRegionsNote = "Note: Prizes can only be awarded to participants in the following " +
                    "currencies and regions:\n\n" + getSupportedRegions(eventDetails) + "\n\n";
        }

        String finishedInstructions = instructionsTemplate
                .replaceAll(
                        "\\{\\{event.base-url\\}\\}",
                        WebClientUtils.getBaseUrl(request, false)
                )
                .replaceAll(
                        "\\{\\{tokens.challenge.expiration\\}\\}",
                        String.valueOf(configProperties.getApplication().getTokens().getChallenge().getExpiration())
                )
                .replace("{{event.start-date}}", formattedStartDate)
                .replace("{{event.end-date}}", formattedEndDate)
                .replace("{{event.prize-regions-note}}", prizeRegionsNote)
                .replace("{{event.prize-info}}", prizeInfo);

        finishedInstructions = applyOptionalLine(
            finishedInstructions,
            "Terms and Conditions: {{event.terms-and-conditions-url}}",
            eventDetails.getTermsAndConditionsUrl()
        );
        finishedInstructions = applyOptionalLine(
            finishedInstructions,
            "Support: {{event.support-url}}",
            eventDetails.getSupportUrl()
        );

        return ResponseEntity
                .status(HttpStatus.OK)
                .contentType(MediaType.TEXT_PLAIN)
                .body(finishedInstructions);
    }

    @GetMapping("/api/owasp-ordering")
    public ResponseEntity<ChallengeResponseDto> getChallenge(HttpServletRequest request) {
        eventService.getValidatedEventDetails(request);

        List<Top10Item> originalList = configProperties.getOwasp().getTop10().getItems();
        List<Top10Item> shuffledList = new ArrayList<>(originalList);
        Collections.shuffle(shuffledList);

        List<String> titlesList = new ArrayList<>();
        List<Integer> correctAnswer = new ArrayList<>();

        for (Top10Item shuffledItem : shuffledList) {
            titlesList.add(shuffledItem.getTitle());
        }

        for (int correctPos = 0; correctPos < originalList.size(); correctPos++) {
            Top10Item correctItem = originalList.get(correctPos);
            int shuffledPos = shuffledList.indexOf(correctItem);
            correctAnswer.add(shuffledPos);
        }

        String token = tokenService.generateToken();
        challengeCache.storeOrder(token, correctAnswer);
        log.debug("Stored order for token {}: {}", token, correctAnswer);

        return ResponseEntity.ok(new ChallengeResponseDto(titlesList, token));
    }

    @PostMapping("/api/owasp-ordering")
    public ResponseEntity<String> submitOrder(
        HttpServletRequest request,
        @RequestBody IndexSubmissionRequest indexSubmissionRequest
    ) {
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);

        List<Integer> cachedOrder = challengeCache.getOrder(indexSubmissionRequest.getToken());
        log.debug("Retrieved order for token {}: {}", indexSubmissionRequest.getToken(), cachedOrder);

        if (
            !tokenService.isTokenValid(indexSubmissionRequest.getToken()) ||
            cachedOrder == null || cachedOrder.isEmpty()
        ) {
            return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.TEXT_PLAIN)
                .body(incompleteTemplate.replace(
                    "{{incomplete-reasons}}", "Invalid or expired token")
                );
        }

        String responseTemplate;
        HttpStatus responseStatus;
        boolean isCorrectOrder = cachedOrder.equals(indexSubmissionRequest.getOrderedList());
        if (isCorrectOrder && eventDetails.isPrizeless()) {
            // Bragging rights only: nothing to mint, prove or claim.
            responseTemplate = COMPLETE_FIRST_LINE + "\n\nYou cleared it!";
            responseStatus = HttpStatus.OK;
        } else if (isCorrectOrder) {
            // The player picks a currency later, at /api/proof, so the token has to outlast every
            // currency's window; the chosen currency's own deadline is enforced at /api/claim.
            Instant claimEnd = PrizeClaimWindows.latestEnd(eventDetails);
            if (claimEnd == null) {
                log.error("No currency on this event has a prize claim end date configured");
                throw new IllegalStateException("Prize claim end date is not configured for this event");
            }

            String completionId = tokenService.generateUniqueCompletionId();
            String completionToken = tokenService.generateCompletionToken(
                completionId,
                Date.from(claimEnd)
            );

            tokenService.storeCompletionToken(completionId, completionToken);

            // Public-machine mode hides the completion token from the public
            // machine. The player picks it up on their own device via a
            // pickup URL (rendered as QR on /qr-display). Without this branch
            // anyone watching the public screen would see the token in plain
            // text and could race the player to /api/proof.
            if (Boolean.TRUE.equals(eventDetails.getPublicMachineMode())) {
                String pickupToken = tokenService.generatePickupToken();
                String eventName = EventUtils.getEventName(request);
                tokenService.storePickupRecord(
                    eventName,
                    pickupToken,
                    new PickupRecord(completionId, completionToken, resolveSingleCurrency(eventDetails))
                );

                String baseUrl = WebClientUtils.getBaseUrl(request, false);
                String qrDisplayUrl = baseUrl + "/qr-display?t=" + pickupToken;
                String pickupUrl = baseUrl + "/pickup?t=" + pickupToken;
                String publicBody = completePublicTemplate
                    .replace("{{qr-display-url}}", qrDisplayUrl)
                    .replace("{{pickup-url}}", pickupUrl);
                responseTemplate = COMPLETE_FIRST_LINE + "\n\n" + publicBody;
            } else {
                String body = completeTemplate
                    .replace("{{completion-id}}", completionId)
                    .replace("{{completion-token}}", completionToken)
                    .replace("{{event.supported-currencies}}", getSupportedRegions(eventDetails));
                // When the event only has one currency configured, there's no
                // real choice for the player to make — replace the placeholder
                // with the lone code so the player doesn't have to hand-edit the
                // JSON they post to /api/proof. If multiple currencies are
                // configured, leave "<currency code>" in place: the player picks.
                body = applySingleCurrency(body, eventDetails);
                responseTemplate = COMPLETE_FIRST_LINE + "\n\n" + body;
            }
            responseStatus = HttpStatus.OK;
        } else {
            responseTemplate = incompleteTemplate.replace(
                "{{incomplete-reasons}}", "Incorrect order. Please try again."
            );
            responseStatus = HttpStatus.BAD_REQUEST;
        }

        challengeCache.removeEntry(indexSubmissionRequest.getToken());

        return ResponseEntity
            .status(responseStatus)
            .contentType(MediaType.TEXT_PLAIN)
            .body(responseTemplate);
    }

    // If value is non-blank, substitutes it for the lone placeholder in lineTemplate.
    // If blank/null, removes the whole line (including its trailing newline).
    private String applyOptionalLine(String body, String lineTemplate, String value) {
        if (value == null || value.isBlank()) {
            return body.replace(lineTemplate + "\n", "").replace(lineTemplate, "");
        }
        int placeholderStart = lineTemplate.indexOf("{{");
        int placeholderEnd = lineTemplate.indexOf("}}", placeholderStart) + 2;
        String placeholder = lineTemplate.substring(placeholderStart, placeholderEnd);
        return body.replace(placeholder, value);
    }

    // Returns the rendered complete-template body with the "<currency code>"
    // placeholder replaced by the event's lone currency code when exactly one
    // currency is configured. Otherwise returns the body unchanged so the
    // player still picks from the listed options.
    static String applySingleCurrency(String body, EventDetails eventDetails) {
        if (eventDetails == null
            || eventDetails.getCurrencies() == null
            || eventDetails.getCurrencies().size() != 1) {
            return body;
        }
        String onlyCurrency = eventDetails.getCurrencies().keySet().iterator().next();
        return body.replace("<currency code>", onlyCurrency);
    }

    // Returns the lone configured currency code, or null when zero or
    // more-than-one currencies. The pickup page uses this to put a concrete
    // value in the canonical redemption JSON when only one is available.
    static String resolveSingleCurrency(EventDetails eventDetails) {
        if (eventDetails == null
            || eventDetails.getCurrencies() == null
            || eventDetails.getCurrencies().size() != 1) {
            return null;
        }
        return eventDetails.getCurrencies().keySet().iterator().next();
    }

    private String getSupportedRegions(EventDetails eventDetails) {
        if (eventDetails == null || eventDetails.getCurrencies() == null || eventDetails.getCurrencies().isEmpty()) {
            return "N/A";
        }

        StringBuilder regions = new StringBuilder();

        eventDetails.getCurrencies().entrySet().stream()
            .sorted(java.util.Map.Entry.comparingByKey())
            .forEach(entry -> {
                regions.append(entry.getKey()).append(": ");

                if (entry.getValue().getRegions() != null && !entry.getValue().getRegions().isEmpty()) {
                    List<String> sortedRegions = entry.getValue().getRegions().stream()
                        .sorted()
                        .toList();
                    regions.append(String.join(", ", sortedRegions));
                }

                regions.append("\n");
            });

        return regions.toString();
    }
}
