package dev.dogeared.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.ClaimRequestDto;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.CompletionMeta;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.LeaderboardEntry;
import dev.dogeared.model.TranscriptExposure;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.egifter.EGifterOrdersRequest;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import dev.dogeared.service.AliasUtils;
import dev.dogeared.service.DateFormatter;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.PlainText;
import dev.dogeared.service.PrizeClaimWindows;
import dev.dogeared.service.RedisJsonService;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import dev.dogeared.service.TranscriptService;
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
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class Top10Controller {

    private final TokenService tokenService;
    private final EGifterService egifterService;
    private final ConfigProperties configProperties;
    private final EventService eventService;
    private final ObjectMapper objectMapper;
    private final RedisJsonService redisJsonService;
    private final TranscriptService transcriptService;

    private final String leaderboardHtmlTemplate;
    private final String leaderboardCssTemplate;
    private final String leaderboardEntryTemplate;
    private final String proofTemplate;
    private final String claimTemplate;

    private static final String qrCodeBaseUrl = "https://api.qrserver.com/v1/create-qr-code/?" +
            "color=ffffff&bgcolor=000000&size=100x100&data=";

    private final Logger log = LoggerFactory.getLogger(Top10Controller.class);

    public Top10Controller(
        TokenService tokenService, EGifterService egifterService,
        ConfigProperties configProperties,
        EventService eventService, ObjectMapper objectMapper,
        RedisJsonService redisJsonService, TranscriptService transcriptService
    ) {
        this.tokenService = tokenService;
        this.egifterService = egifterService;
        this.configProperties = configProperties;
        this.eventService = eventService;
        this.objectMapper = objectMapper;
        this.redisJsonService = redisJsonService;
        this.transcriptService = transcriptService;

        this.leaderboardHtmlTemplate = loadTemplate("templates/leaderboard.html");
        this.leaderboardCssTemplate = loadTemplate("templates/leaderboard.css");
        this.leaderboardEntryTemplate = loadTemplate("templates/leaderboard-entry.html");
        this.proofTemplate = loadTemplate("templates/proof.tmplt.txt");
        this.claimTemplate = loadTemplate("templates/claim.tmplt.txt");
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

    // A zero-prize event has nothing to prove or claim, and we don't want to hint that it could.
    private static void rejectIfPrizeless(EventDetails eventDetails) {
        if (eventDetails.isPrizeless()) {
            throw new VerificationException("This event does not accept submissions.");
        }
    }

    @PostMapping("/api/proof")
    public ResponseEntity<String> proof(
        HttpServletRequest request,
        @RequestBody CompleteSubmissionRequest completeSubmissionRequest
    ) {
        // Get event details - may throw InvalidEventException handled by GlobalExceptionHandler
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);
        rejectIfPrizeless(eventDetails);

        // Step 1: Validate the request URL
        String verifyUrl = validateAndExtractUrl(completeSubmissionRequest);

        // Step 2: Determine and validate the SCM provider (GitHub/GitLab)
        SCMValidationContext context = validateSCMProvider(verifyUrl);

        // Step 3: Extract the username from the URL
        String scmUsername = context.scmUserValidationService().extractUsernameFromUrl(verifyUrl);

        // Step 4: Check if the user has already won a prize (prevent duplicates)
        String completionKey = EventUtils.getCompletionKey(
            request,
            KeyStorePrefix.COMPLETE.toString(),
            context.scm().name(), scmUsername
        );
        validateUserHasNotWonPrize(completionKey);

        // Step 4b: Check if the user has already submitted proof (check for CLAIM records)
        String eventName = EventUtils.getEventName(request);
        String claimKeyPattern = KeyStorePrefix.CLAIM + ":" + eventName + ":*";
        List<ClaimRecord> existingClaims = tokenService.getClaimsByPattern(claimKeyPattern, 1000);
        for (ClaimRecord claim : existingClaims) {
            if (claim.getVerifyUrl().equals(verifyUrl)) {
                throw new VerificationException("You have already submitted proof. Each user can only submit proof once.");
            }
        }

        // Step 5: Validate that the SCM account meets minimum age requirements
        validateAccountAge(context.scmUserValidationService(), scmUsername);

        // Step 6: Fetch and validate the content from the provided URL
        String content = fetchAndValidateContent(context.scmUserValidationService(), verifyUrl);

        // Step 7: Parse the content as JSON and extract both completion token and completion ID
        CompletionRecord completionRecord = parseAndExtractCompletionToken(content);

        // Step 8: Validate currency is configured in EventDetails
        validateCurrency(completionRecord, eventDetails);

        // Step 9: Validate the completion token (JWT signature and expiration)
        validateCompletionToken(completionRecord.completionToken());

        // Step 10: Verify the completion token matches Redis and validate JWT
        verifyTokenInRedis(completionRecord);

        // Generate new claimId and claimToken
        String claimId = tokenService.generateUniqueClaimId();

        // The claim token expires with the window of the currency the player chose (validated in
        // step 8), so it can't outlive the deadline it will be checked against at /api/claim.
        PrizeClaimWindows.Window window =
            PrizeClaimWindows.forCurrency(eventDetails, completionRecord.currency());
        if (!window.isConfigured()) {
            log.error("Prize claim window is not configured for currency {}", completionRecord.currency());
            throw new IllegalStateException(
                "Prize claim dates are not configured for currency " + completionRecord.currency());
        }

        String claimToken = tokenService.generateClaimToken(
            claimId,
            Date.from(window.end())
        );

        // Store claim record in Redis with key: claim:<event>:<claimId>.
        // completionId is stamped here so /api/claim can update the
        // pickup_claim:<event>:<completionId> reverse index without re-deriving
        // it from the verifyUrl.
        String claimKey = KeyStorePrefix.CLAIM + ":" + eventName + ":" + claimId;
        ClaimRecord claimRecord = new ClaimRecord(
            claimId,
            Instant.now().toString(),
            claimToken,
            completionRecord.currency(),
            verifyUrl,
            completionRecord.completionId()
        );
        // Copy the completion's skill metrics (chatbot Gauntlet level +
        // messages) onto the claim so the leaderboard can rank by them. Null
        // for OWASP-ordering wins and legacy completions, which is fine — the
        // leaderboard renders a placeholder for rows without metrics.
        CompletionMeta completionMeta = tokenService.getCompletionMeta(completionRecord.completionId());
        if (completionMeta != null) {
            claimRecord.setMaxLevel(completionMeta.getMaxLevel());
            claimRecord.setMessages(completionMeta.getMessages());
        }
        redisJsonService.set(claimKey, claimRecord);

        // Join the chatbot transcript to this leaderboard row by backfilling the
        // claimId onto the transcript (keyed by completionId). Best-effort / no-op
        // unless transcript capture is enabled; OWASP-ordering wins have no
        // transcript and simply match nothing.
        transcriptService.stampClaim(completionRecord.completionId(), claimId);

        // Reverse index so the public-machine pickup page can resume mid-flow
        // on revisit: completionId → {claimId, claimToken}. Written for every
        // successful proof (not just public-machine ones) because the cost is
        // trivial and there's no clean way to detect the caller's mode here.
        tokenService.storePickupClaimRef(
            eventName,
            completionRecord.completionId(),
            new PickupClaimRef(claimId, claimToken, null)
        );

        // Remove the ordered record from Redis since it's been successfully used
        tokenService.removeCompletionToken(completionRecord.completionId());

        // After step 10: Reduce available prizes by 1
        try {
            eventService.claimPrize(eventName);
        } catch (Exception e) {
            log.error("Order succeeded but failed to update prize count.", e);
        }

        String response = proofTemplate
            .replace("{{alias}}", PlainText.safe(AliasUtils.generateAlias(claimId)))
            .replace("{{claim-id}}", PlainText.safe(claimId))
            .replace("{{claim-token}}", PlainText.safe(claimToken))
            .replace("{{currency}}", PlainText.safe(completionRecord.currency()))
            .replace("{{event.claim-start}}", DateFormatter.formatInstant(window.start(), eventDetails.getTimezone()))
            .replace("{{event.claim-end}}", DateFormatter.formatInstant(window.end(), eventDetails.getTimezone()));

        return ResponseEntity
            .status(HttpStatus.OK)
            .contentType(MediaType.TEXT_PLAIN)
            .body(response);
    }

    @PostMapping("/api/claim")
    public ResponseEntity<String> claim(
        HttpServletRequest request,
        @RequestBody ClaimRequestDto claimRequestDto
    ) {
        // Get event details - may throw InvalidEventException handled by GlobalExceptionHandler
        EventDetails eventDetails = eventService.getEventDetails(EventUtils.getEventName(request));
        rejectIfPrizeless(eventDetails);

        if (claimRequestDto.getClaimId() == null || claimRequestDto.getClaimId().trim().isEmpty()) {
            throw new VerificationException("claimId is required");
        }
        if (claimRequestDto.getClaimToken() == null || claimRequestDto.getClaimToken().trim().isEmpty()) {
            throw new VerificationException("claimToken is required");
        }

        if (!tokenService.isTokenValid(claimRequestDto.getClaimToken())) {
            throw new VerificationException("Invalid or expired claim token");
        }

        String eventName = EventUtils.getEventName(request);
        String claimKey = KeyStorePrefix.CLAIM + ":" + eventName + ":" + claimRequestDto.getClaimId();
        ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);

        if (claimRecord == null) {
            throw new VerificationException("Claim record not found");
        }

        if (!claimRecord.getClaimToken().equals(claimRequestDto.getClaimToken())) {
            throw new VerificationException("Claim token mismatch");
        }

        // The window belongs to the currency on the claim record — the one chosen at /api/proof —
        // not to the event, so two players on the same event can have different deadlines.
        Instant now = Instant.now();
        PrizeClaimWindows.Window window =
            PrizeClaimWindows.forCurrency(eventDetails, claimRecord.getCurrency());
        if (!window.isConfigured()) {
            throw new VerificationException("Prize claim dates are not configured for this currency");
        }
        if (now.isBefore(window.start())) {
            String formattedStartDate = DateFormatter.formatInstant(window.start(), eventDetails.getTimezone());
            throw new VerificationException("Prize claiming has not started yet. Please try again after " + formattedStartDate);
        }
        if (now.isAfter(window.end())) {
            String formattedEndDate = DateFormatter.formatInstant(window.end(), eventDetails.getTimezone());
            throw new VerificationException("Prize claiming has ended. The deadline was " + formattedEndDate);
        }

        SCMValidationContext context = validateSCMProvider(claimRecord.getVerifyUrl());
        String scmUsername = context.scmUserValidationService().extractUsernameFromUrl(claimRecord.getVerifyUrl());

        String completionKey = EventUtils.getCompletionKey(
            KeyStorePrefix.COMPLETE.toString(), eventName, context.scm().name(), scmUsername
        );
        if (tokenService.hasUserAlreadyWonPrize(completionKey)) {
            throw new VerificationException("You have already claimed your prize. Each user can only claim once.");
        }

        CompletionRecord completionRecord = new CompletionRecord(
            claimRequestDto.getClaimId(),
            claimRequestDto.getClaimToken(),
            claimRecord.getCurrency()
        );
        EGifterOrdersResponse egifterResponse = orderEGiftCard(request, eventDetails, completionRecord);

        completeVerification(
            completionKey, claimRecord.getVerifyUrl(), claimRequestDto.getClaimId(), egifterResponse
        );

        EGifterOrdersResponse.ClaimData claimData =
            egifterResponse.getLineItems().getFirst().getClaimData().getFirst();
        String response = claimTemplate
            .replace("{{claim-link}}", PlainText.safe(claimData.getClaimLink()))
            .replace("{{challenge-token}}", PlainText.safe(claimData.getClaimLinkChallengeAnswer()))
            .replace("{{claim-id}}", PlainText.safe(claimRecord.getClaimId()))
            .replace("{{po-number}}", PlainText.safe(egifterResponse.getPoNumber()));

        // Stash the rendered claim response on the pickup_claim reverse index
        // so a returning player on the public-machine pickup page sees the
        // gift-card link again instead of an empty Step 4. completionId is
        // null on legacy ClaimRecords (pre-feature); skip the write rather
        // than guess. The reverse-index TTL was set at /api/proof time —
        // re-storing here refreshes it to a fresh 30 minutes from claim time.
        if (claimRecord.getCompletionId() != null) {
            tokenService.storePickupClaimRef(
                eventName,
                claimRecord.getCompletionId(),
                new PickupClaimRef(claimRecord.getClaimId(), claimRecord.getClaimToken(), response)
            );
        }

        return ResponseEntity
            .status(HttpStatus.OK)
            .contentType(MediaType.TEXT_PLAIN)
            .body(response);
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<String> getLeaderboard(HttpServletRequest request) {
        try {
            String eventName = EventUtils.getEventName(request);
            EventDetails eventDetails = eventService.getEventDetails(eventName);

            String keyPattern = KeyStorePrefix.CLAIM + ":" + eventName + ":*";

            int numLeaderboard = configProperties.getApplication().getNumLeaderboard();
            List<ClaimRecord> claimRecords = tokenService.getClaimsByPattern(keyPattern, numLeaderboard);

            List<LeaderboardEntry> leaderboardEntries = new ArrayList<>(claimRecords.stream()
                .map(claimRecord -> {
                    LeaderboardEntry entry = new LeaderboardEntry(
                        AliasUtils.generateAlias(claimRecord.getClaimId()),
                        claimRecord.getTimestamp(),
                        claimRecord.getMaxLevel(),
                        claimRecord.getMessages());
                    // Join key for the transcript drill-in (data-claim-id on the row).
                    entry.setClaimId(claimRecord.getClaimId());
                    return entry;
                })
                .toList());

            int actualWinners = leaderboardEntries.size();
            if (actualWinners < numLeaderboard) {
                String currentTime = Instant.now().toString();
                for (int i = actualWinners; i < numLeaderboard; i++) {
                    leaderboardEntries.add(new LeaderboardEntry("No winner yet - " + (i + 1), currentTime));
                }
            }

            StringBuilder entriesHtml = new StringBuilder();
            int rank = 1;

            for (LeaderboardEntry entry : leaderboardEntries) {
                ConfigProperties.RoboHash robohash = configProperties.getRoboHash();
                String robohashUrl = robohash.getBaseUrl() +
                    "/set_" + robohash.getSet() +
                    "/bgset_" + robohash.getBgset() +
                    "/size_" + robohash.getSize()  +
                    "/" + entry.getId() + ".png";

                String formattedTimestamp = DateFormatter.formatInstant(
                    entry.getTimestamp(), eventDetails.getTimezone()
                );

                // Skill columns: em dash when a row has no recorded metrics
                // (placeholder rows, OWASP-ordering wins, legacy claims). Use
                // the HTML entity so the Java source stays ASCII-clean.
                String levelText = entry.getMaxLevel() == null
                    ? "&mdash;" : "L" + entry.getMaxLevel();
                String messagesText = entry.getMessages() == null
                    ? "&mdash;" : entry.getMessages() + " msg";

                String entryHtml = leaderboardEntryTemplate
                    .replace("{{RANK}}", String.valueOf(rank++))
                    .replace("{{AVATAR_URL}}", robohashUrl)
                    .replace("{{COMPLETION_ID}}", entry.getId())
                    .replace("{{CLAIM_ID}}", entry.getClaimId() == null ? "" : entry.getClaimId())
                    .replace("{{TIMESTAMP}}", formattedTimestamp)
                    .replace("{{LEVEL}}", levelText)
                    .replace("{{MESSAGES}}", messagesText);

                entriesHtml.append(entryHtml);
            }

            String formattedStartDate =
                DateFormatter.formatInstant(eventDetails.getStartDate(), eventDetails.getTimezone());
            String formattedEndDate =
                DateFormatter.formatInstant(eventDetails.getEndDate(), eventDetails.getTimezone());

            String eventDetailsHtml;
            if (eventDetails.isPrizeless()) {
                // Bragging-rights event: dates only, no prize totals.
                eventDetailsHtml = String.format(
                    "<div class=\"event-info-row\">" +
                    "<span class=\"event-info-item\"><strong>Start:</strong> %s</span>" +
                    "<span class=\"event-info-item\"><strong>End:</strong> %s</span>" +
                    "</div>",
                    formattedStartDate,
                    formattedEndDate
                );
            } else {
                eventDetailsHtml = String.format(
                    "<div class=\"event-info-row\">" +
                    "<span class=\"event-info-item\"><strong>Start:</strong> %s</span>" +
                    "<span class=\"event-info-item\"><strong>Total Prizes:</strong> %d</span>" +
                    "</div>" +
                    "<div class=\"event-info-row\">" +
                    "<span class=\"event-info-item\"><strong>End:</strong> %s</span>" +
                    "<span class=\"event-info-item\"><strong>Claimed Prizes:</strong> %d</span>" +
                    "</div>",
                    formattedStartDate,
                    eventDetails.getMaxPrizes(),
                    formattedEndDate,
                    eventDetails.getClaimedPrizes()
                );
            }

            String encodedBaseUrl = WebClientUtils.getBaseUrl(request);
            String qrCodeURL = qrCodeBaseUrl + encodedBaseUrl;

            String html = leaderboardHtmlTemplate
                .replace("{{CSS_CONTENT}}", leaderboardCssTemplate)
                .replace("{{EVENT_DETAILS}}", eventDetailsHtml)
                .replace("{{LEADERBOARD_ENTRIES}}", entriesHtml.toString());

            Boolean showQrCode = eventDetails.getLeaderboardQrCode();
            if (showQrCode == null || showQrCode) {
                html = html.replace("{{EVENT_QR_CODE_URL}}", qrCodeURL);
            } else {
                html = html.replaceAll(
                    "(?s)\\s*<div class=\"qr-code\">.*?<img[^>]*>.*?</div>\\s*",
                    ""
                );
            }

            // A small head script drives the page: (1) which exposure the event
            // uses, so rows are only made clickable when transcripts are shown;
            // (2) a JS-driven reload rather than <meta http-equiv="refresh"> so
            // the drill-in can pause auto-refresh while a viewer reads a transcript
            // (a hard meta refresh would close the modal).
            TranscriptExposure exposure = TranscriptExposure.parse(eventDetails.getTranscriptExposure());
            StringBuilder headScript = new StringBuilder("<script>window.__transcriptExposure=\"")
                .append(exposure.name().toLowerCase()).append("\";");
            Integer refreshInterval = eventDetails.getLeaderboardRefresh();
            if (refreshInterval != null && refreshInterval > 0) {
                headScript.append("window.__lbRefreshSeconds=").append(refreshInterval).append(";");
            }
            headScript.append("</script>");
            html = html.replace("{{META_REFRESH}}", headScript.toString());

            return ResponseEntity
                .status(HttpStatus.OK)
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html);

        } catch (InvalidEventException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error retrieving leaderboard", e);
            String errorHtml = "<!DOCTYPE html>\n<html>\n<head>\n    <meta charset=\"UTF-8\">\n    <title>Leaderboard</title>\n</head>\n<body>\n    <h1>Leaderboard</h1>\n    <p>No completions found.</p>\n</body>\n</html>";
            return ResponseEntity
                .status(HttpStatus.OK)
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(errorHtml);
        }
    }

    private String getSupportedRegions(EventDetails eventDetails) {
        if (eventDetails == null || eventDetails.getCurrencies() == null || eventDetails.getCurrencies().isEmpty()) {
            return "N/A";
        }

        StringBuilder regions = new StringBuilder();

        eventDetails.getCurrencies().entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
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

    private String validateAndExtractUrl(CompleteSubmissionRequest request) {
        if (request.getVerifyUrl() == null || request.getVerifyUrl().trim().isEmpty()) {
            throw new VerificationException("URL is required");
        }
        return request.getVerifyUrl().trim();
    }

    private SCMValidationContext validateSCMProvider(String verifyUrl) {
        SCMUserValidation.SupportedSCM scm;
        try {
            scm = SCMUserValidation.determineSCMProvider(verifyUrl);
        } catch (IllegalArgumentException e) {
            throw new VerificationException("Unsupported SCM provider in URL: " + verifyUrl);
        }

        SCMUserValidation scmUserValidationService = SCMUserValidation.instances.get(scm);
        if (scmUserValidationService == null) {
            throw new VerificationException("Unsupported SCM provider in URL: " + verifyUrl);
        }

        return new SCMValidationContext(scm, scmUserValidationService);
    }

    private void validateUserHasNotWonPrize(String key) {
        if (tokenService.hasUserAlreadyWonPrize(key)) {
            throw new VerificationException("You have already won your prize. Each user can only win once.");
        }
    }

    private void validateAccountAge(SCMUserValidation scmUserValidationService, String scmUsername) {
        int minDays = configProperties.getApplication().getScmAccountMinDays();
        boolean isAccountOldEnough = scmUserValidationService.isAccountOldEnough(scmUsername, minDays);

        if (!isAccountOldEnough) {
            throw new VerificationException("SCM account is not old enough (minimum " + minDays + " days required)");
        }
    }

    private String fetchAndValidateContent(SCMUserValidation scmUserValidationService, String verifyUrl) {
        try {
            String content = scmUserValidationService.fetchContent(verifyUrl, configProperties.getApplication().getCompletionFileMaxSize());

            if (content == null) {
                throw new VerificationException("Failed to retrieve content from URL");
            }

            return content;
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to fetch content from URL: {}", verifyUrl, e);
            throw new VerificationException("Could not fetch content from the provided URL.");
        }
    }

    private CompletionRecord parseAndExtractCompletionToken(String content) {
        try {
            JsonNode contentNode = objectMapper.readTree(content);

            JsonNode completionTokenNode = contentNode.get("completionToken");
            if (completionTokenNode == null || completionTokenNode.isNull()) {
                throw new VerificationException("completionToken not found in content");
            }

            String completionToken = completionTokenNode.asText();
            if (completionToken == null || completionToken.trim().isEmpty()) {
                throw new VerificationException("completionToken is empty");
            }

            JsonNode completionIdNode = contentNode.get("completionId");
            if (completionIdNode == null || completionIdNode.isNull()) {
                throw new VerificationException("completionId not found in content");
            }

            String completionId = completionIdNode.asText();
            if (completionId == null || completionId.trim().isEmpty()) {
                throw new VerificationException("completionId is empty");
            }

            JsonNode currencyNode = contentNode.get("currency");
            if (currencyNode == null || currencyNode.isNull()) {
                throw new VerificationException("currency not found in content");
            }

            String currency = currencyNode.asText();
            if (currency == null || currency.trim().isEmpty()) {
                throw new VerificationException("currency is empty");
            }

            return new CompletionRecord(completionId, completionToken, currency);
        } catch (VerificationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to parse completion content as JSON", e);
            throw new VerificationException("Could not parse content as JSON. Ensure the file at the URL is valid JSON.");
        }
    }

    private void validateCurrency(CompletionRecord completionRecord, EventDetails eventDetails) {
        if (eventDetails.getCurrencies() == null || eventDetails.getCurrencies().isEmpty()) {
            throw new VerificationException("No currencies configured for this event");
        }

        if (!eventDetails.getCurrencies().containsKey(completionRecord.currency())) {
            throw new VerificationException("Invalid currency: " + completionRecord.currency() +
                ". Supported currencies: " + String.join(", ", eventDetails.getCurrencies().keySet()));
        }
    }

    private void validateCompletionToken(String completionToken) {
        if (!tokenService.isTokenValid(completionToken)) {
            throw new VerificationException("Invalid or expired completion token");
        }
    }

    private void verifyTokenInRedis(CompletionRecord completionRecord) {
        String storedToken = tokenService.getCompletionToken(completionRecord.completionId());
        if (storedToken == null) {
            throw new VerificationException("Completion token not found");
        }

        if (!storedToken.equals(completionRecord.completionToken())) {
            throw new VerificationException("Completion token mismatch");
        }
    }

    private EGifterOrdersResponse orderEGiftCard(
        HttpServletRequest request, EventDetails eventDetails, CompletionRecord completionRecord
    ) {
        String poNumber = "PO-" + UUID.randomUUID().toString();
        EGifterOrdersRequest ordersRequest =
            EGifterOrdersRequest.oneRewardsChoiceCard(eventDetails, completionRecord.currency(), poNumber);

        try {
            return egifterService.createOrder(ordersRequest);
        } catch (Exception e) {
            log.error("Failed to order eGift card from eGifter", e);
            throw new VerificationException("Failed to order eGift card. Please try again or contact support.");
        }
    }

    private void completeVerification(
        String completionKey, String verifyUrl,
        String completionId, EGifterOrdersResponse eGifterOrdersResponse
    ) {
        tokenService.storePrizeCompletion(completionKey, verifyUrl, completionId, eGifterOrdersResponse);
        tokenService.removeCompletionToken(completionId);
    }

    private record SCMValidationContext(SCMUserValidation.SupportedSCM scm, SCMUserValidation scmUserValidationService) {}

    private record CompletionRecord(String completionId, String completionToken, String currency) {}
}
