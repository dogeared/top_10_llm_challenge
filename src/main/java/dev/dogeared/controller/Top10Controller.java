package dev.dogeared.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.ClaimRequestDto;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.LeaderboardEntry;
import dev.dogeared.model.Top10Item;
import dev.dogeared.model.egifter.EGifterOrdersRequest;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import dev.dogeared.service.AliasUtils;
import dev.dogeared.service.ChallengeCache;
import dev.dogeared.service.DateFormatter;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.RedisJsonService;
import dev.dogeared.service.SCMUserValidation;
import dev.dogeared.service.TokenService;
import dev.dogeared.service.WebClientUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class Top10Controller {

    private final TokenService tokenService;
    private final EGifterService egifterService;
    private final ConfigProperties configProperties;
    private final ChallengeCache challengeCache;
    private final EventService eventService;
    private final ObjectMapper objectMapper;
    private final RedisJsonService redisJsonService;

    private static String instructionsTemplate = "";
    private static String completeTemplate = "";
    private static String incompleteTemplate = "";
    private static String leaderboardHtmlTemplate = "";
    private static String leaderboardCssTemplate = "";
    private static String leaderboardEntryTemplate = "";
    private static String proofTemplate = "";
    private static String claimTemplate = "";

    private final static String qrCodeBaseUrl = "https://api.qrserver.com/v1/create-qr-code/?" +
            "color=ffffff&bgcolor=000000&size=100x100&data=";

    private final Logger log = LoggerFactory.getLogger(Top10Controller.class);

    public Top10Controller(
        TokenService tokenService, EGifterService egifterService,
        ConfigProperties configProperties, ChallengeCache challengeCache,
        EventService eventService, ObjectMapper objectMapper,
        RedisJsonService redisJsonService
    ) {
        this.tokenService = tokenService;
        this.egifterService = egifterService;
        this.configProperties = configProperties;
        this.challengeCache = challengeCache;
        this.eventService = eventService;
        this.objectMapper = objectMapper;
        this.redisJsonService = redisJsonService;

        try {
            // Load instructions template
            InputStream inputStream = getClass().getClassLoader().getResourceAsStream("templates/instructions.tmplt.txt");
            instructionsTemplate = new String(inputStream.readAllBytes());

            // Load complete & incomplete template
            InputStream completeStream = getClass().getClassLoader().getResourceAsStream("templates/complete.tmplt.txt");
            completeTemplate = new String(completeStream.readAllBytes());

            // Load complete & incomplete template
            InputStream incompleteStream = getClass().getClassLoader().getResourceAsStream("templates/incomplete.tmplt.txt");
            incompleteTemplate = new String(incompleteStream.readAllBytes());

            // Load leaderboard templates
            InputStream htmlTemplateStream = getClass().getClassLoader().getResourceAsStream("templates/leaderboard.html");
            leaderboardHtmlTemplate = new String(htmlTemplateStream.readAllBytes());

            InputStream cssTemplateStream = getClass().getClassLoader().getResourceAsStream("templates/leaderboard.css");
            leaderboardCssTemplate = new String(cssTemplateStream.readAllBytes());

            InputStream entryTemplateStream = getClass().getClassLoader().getResourceAsStream("templates/leaderboard-entry.html");
            leaderboardEntryTemplate = new String(entryTemplateStream.readAllBytes());

            InputStream proofTemplateStream = getClass().getClassLoader().getResourceAsStream("templates/proof.tmplt.txt");
            proofTemplate = new String(proofTemplateStream.readAllBytes());

            InputStream claimTemplateStream = getClass().getClassLoader().getResourceAsStream("templates/claim.tmplt.txt");
            claimTemplate = new String(claimTemplateStream.readAllBytes());
        } catch (Exception e) {
            log.error("Failed to load templates", e);
        }
    }

    @GetMapping("/")
    public ResponseEntity<String> getInstructions(HttpServletRequest request) {
        // Get event details - may throw InvalidEventException handled by @ExceptionHandler
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);
        int prizesLeft = eventDetails.getMaxPrizes() - eventDetails.getClaimedPrizes();

        // Format event dates
        String formattedStartDate =
                DateFormatter.formatInstant(eventDetails.getStartDate(), eventDetails.getTimezone());
        String formattedEndDate =
                DateFormatter.formatInstant(eventDetails.getEndDate(), eventDetails.getTimezone());

        String prizeInfo = "\n" +
                "The challenge has a total of " + eventDetails.getMaxPrizes() + " prizes. " +
                eventDetails.getClaimedPrizes() + " prizes have been claimed. " +
                "There " + ((prizesLeft == 1) ? "is " : "are ") + prizesLeft +
                " prize" + ((prizesLeft == 1) ? " " : "s ") + "remaining.\n";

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
                .replace("{{event.supported-regions}}", getSupportedRegions(eventDetails))
                .replace("{{event.terms-and-conditions-url}}", eventDetails.getTermsAndConditionsUrl())
                .replace("{{event.support-url}}", eventDetails.getSupportUrl())
                .replace("{{event.prize-info}}", prizeInfo);

        return ResponseEntity
                .status(HttpStatus.OK)
                .contentType(MediaType.TEXT_PLAIN)
                .body(finishedInstructions);
    }

    @GetMapping("/api/challenge")
    public ResponseEntity<ChallengeResponseDto> getChallenge(HttpServletRequest request) {
        // Get event details - may throw InvalidEventException handled by @ExceptionHandler
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);
        
        List<Top10Item> originalList = configProperties.getOwasp().getTop10().getItems();
        List<Top10Item> shuffledList = new ArrayList<>(originalList);
        Collections.shuffle(shuffledList);
        
        // Create the response with titles
        List<String> titlesList = new ArrayList<>();
        List<Integer> correctAnswer = new ArrayList<>();
        
        for (Top10Item shuffledItem : shuffledList) {
            titlesList.add(shuffledItem.getTitle());
        }
        
        // For each position in the correct order, find which shuffled position has that item
        for (int correctPos = 0; correctPos < originalList.size(); correctPos++) {
            Top10Item correctItem = originalList.get(correctPos);
            int shuffledPos = shuffledList.indexOf(correctItem);
            correctAnswer.add(shuffledPos);
        }
        
        String token = tokenService.generateToken();
        
        // Store the correct answer in cache with token as key
        challengeCache.storeOrder(token, correctAnswer);
        log.debug("Stored order for token {}: {}", token, correctAnswer);
        
        return ResponseEntity.ok(new ChallengeResponseDto(titlesList, token));
    }

    @PostMapping("/api/challenge")
    public ResponseEntity<String> submitOrder(
        HttpServletRequest request,
        @RequestBody IndexSubmissionRequest indexSubmissionRequest
    ) {
        // Get event details - may throw InvalidEventException handled by @ExceptionHandler
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);

        // Get cached order for this token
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

        String responseTemplate = null;
        HttpStatus responsStatus = HttpStatus.BAD_REQUEST;
        // If the order is correct, generate a completion token
        boolean isCorrectOrder = cachedOrder.equals(indexSubmissionRequest.getOrderedList());
        if (isCorrectOrder) {
            // Check if prizeClaimEndDate is set
            if (eventDetails.getPrizeClaimEndDate() == null) {
                log.error("Prize claim end date is not configured for event");
                throw new IllegalStateException("Prize claim end date is not configured for this event");
            }

            String completionId = tokenService.generateUniqueCompletionId();
            String completionToken = tokenService.generateCompletionToken(
                completionId,
                Date.from(eventDetails.getPrizeClaimEndDate())
            );

            // Store in Redis with completion ID as key and JWT as value
            tokenService.storeCompletionToken(completionId, completionToken);

            responseTemplate = completeTemplate
                .replace("{{completion-id}}", completionId)
                .replace("{{completion-token}}", completionToken)
                .replace("{{event.supported-currencies}}", getSupportedRegions(eventDetails));
            responsStatus = HttpStatus.OK;
        } else {
            responseTemplate = incompleteTemplate.replace(
                "{{incomplete-reasons}}","Incorrect order. Please try again."
            );
            responsStatus = HttpStatus.BAD_REQUEST;
        }

        // Clean up cache entry after use
        challengeCache.removeEntry(indexSubmissionRequest.getToken());

        return ResponseEntity
            .status(responsStatus)
            .contentType(MediaType.TEXT_PLAIN)
            .body(responseTemplate);
    }

    @PostMapping("/api/proof")
    public ResponseEntity<String> proof(
        HttpServletRequest request,
        @RequestBody CompleteSubmissionRequest completeSubmissionRequest
    ) {
        // Get event details - may throw InvalidEventException handled by @ExceptionHandler
        EventDetails eventDetails = eventService.getValidatedEventDetails(request);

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
        // Check if any claim records exist for this user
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

        // Check if prizeClaimEndDate is set
        if (eventDetails.getPrizeClaimEndDate() == null) {
            log.error("Prize claim end date is not configured for event");
            throw new IllegalStateException("Prize claim end date is not configured for this event");
        }

        String claimToken = tokenService.generateClaimToken(
            claimId,
            Date.from(eventDetails.getPrizeClaimEndDate())
        );

        // Store claim record in Redis with key: claim:<event>:<claimId>
        String claimKey = KeyStorePrefix.CLAIM + ":" + eventName + ":" + claimId;
        ClaimRecord claimRecord = new ClaimRecord(
            claimId,
            Instant.now().toString(),
            claimToken,
            completionRecord.currency(),
            verifyUrl
        );
        redisJsonService.set(claimKey, claimRecord);

        // Remove the ordered record from Redis since it's been successfully used
        tokenService.removeCompletionToken(completionRecord.completionId());

        // After step 10: Reduce available prizes by 1
        try {
            eventService.claimPrize(eventName);
        } catch (Exception e) {
            log.error("Order succeeded but failed to update prize count.", e);
            // proof succeeded, but we couldn't update the counter
            // Still return the response so user can claim their prize
            // This is better than losing both the order and the prize count
        }

        // Return JSON response with claimId and claimToken
        String response = proofTemplate
            .replace("{{alias}}", AliasUtils.generateAlias(claimId))
            .replaceAll("\\{\\{claim-id\\}\\}", claimId)
            .replaceAll("\\{\\{claim-token\\}\\}", claimToken)
            .replace("{{currency}}", completionRecord.currency())
            .replace("{{event.claim-start}}", DateFormatter.formatInstant(eventDetails.getPrizeClaimStartDate(), eventDetails.getTimezone()))
            .replace("{{event.claim-end}}", DateFormatter.formatInstant(eventDetails.getPrizeClaimEndDate(), eventDetails.getTimezone()));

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
        // Get event details - may throw InvalidEventException handled by @ExceptionHandler
        EventDetails eventDetails = eventService.getEventDetails(EventUtils.getEventName(request));

        // Validate claimId and claimToken are provided
        if (claimRequestDto.getClaimId() == null || claimRequestDto.getClaimId().trim().isEmpty()) {
            throw new VerificationException("claimId is required");
        }
        if (claimRequestDto.getClaimToken() == null || claimRequestDto.getClaimToken().trim().isEmpty()) {
            throw new VerificationException("claimToken is required");
        }

        // Validate the claimToken (JWT signature and expiration)
        if (!tokenService.isTokenValid(claimRequestDto.getClaimToken())) {
            throw new VerificationException("Invalid or expired claim token");
        }

        // Lookup claim record in Redis using key: claim:<event>:<claimId>
        String eventName = EventUtils.getEventName(request);
        String claimKey = KeyStorePrefix.CLAIM + ":" + eventName + ":" + claimRequestDto.getClaimId();
        ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);

        if (claimRecord == null) {
            throw new VerificationException("Claim record not found");
        }

        // Verify the claimToken passed in matches the stored claimToken
        if (!claimRecord.getClaimToken().equals(claimRequestDto.getClaimToken())) {
            throw new VerificationException("Claim token mismatch");
        }

        // Validate prize claim date window
        Instant now = Instant.now();
        if (eventDetails.getPrizeClaimStartDate() == null || eventDetails.getPrizeClaimEndDate() == null) {
            throw new VerificationException("Prize claim dates are not configured for this event");
        }
        if (now.isBefore(eventDetails.getPrizeClaimStartDate())) {
            String formattedStartDate = DateFormatter.formatInstant(eventDetails.getPrizeClaimStartDate(), eventDetails.getTimezone());
            throw new VerificationException("Prize claiming has not started yet. Please try again after " + formattedStartDate);
        }
        if (now.isAfter(eventDetails.getPrizeClaimEndDate())) {
            String formattedEndDate = DateFormatter.formatInstant(eventDetails.getPrizeClaimEndDate(), eventDetails.getTimezone());
            throw new VerificationException("Prize claiming has ended. The deadline was " + formattedEndDate);
        }

        // Extract SCM details from verifyUrl for proper completion key construction
        SCMValidationContext context = validateSCMProvider(claimRecord.getVerifyUrl());
        String scmUsername = context.scmUserValidationService().extractUsernameFromUrl(claimRecord.getVerifyUrl());

        // Check if user has already claimed a prize (prevent duplicate claims)
        String completionKey = EventUtils.getCompletionKey(
            KeyStorePrefix.COMPLETE.toString(), eventName, context.scm().name(), scmUsername
        );
        if (tokenService.hasUserAlreadyWonPrize(completionKey)) {
            throw new VerificationException("You have already claimed your prize. Each user can only claim once.");
        }

        // All checks passed, now perform steps 11-13

        // Step 11: Obtain prize from eGifter
        // Create a CompletionRecord from the ClaimRecord for compatibility
        CompletionRecord completionRecord = new CompletionRecord(
            claimRequestDto.getClaimId(),
            claimRequestDto.getClaimToken(),
            claimRecord.getCurrency()
        );
        EGifterOrdersResponse egifterResponse = orderEGiftCard(request, eventDetails, completionRecord);

        // Step 12: Complete the verification process by storing the prize record
        // Use the same completionKey we checked earlier
        completeVerification(
            completionKey, claimRecord.getVerifyUrl(), claimRequestDto.getClaimId(), egifterResponse
        );

        // Step 13: Return success response with prize details
        EGifterOrdersResponse.ClaimData claimData =
            egifterResponse.getLineItems().getFirst().getClaimData().getFirst();
        String response = claimTemplate
            .replace("{{claim-link}}", claimData.getClaimLink())
            .replace("{{challenge-token}}", claimData.getClaimLinkChallengeAnswer())
            .replace("{{claim-id}}", claimRecord.getClaimId())
            .replace("{{po-number}}", egifterResponse.getPoNumber());

        return ResponseEntity
            .status(HttpStatus.OK)
            .contentType(MediaType.TEXT_PLAIN)
            .body(response);
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<String> getLeaderboard(HttpServletRequest request) {
        try {
            // Get event details - may throw InvalidEventException handled by @ExceptionHandler
            String eventName = EventUtils.getEventName(request);
            EventDetails eventDetails = eventService.getEventDetails(eventName);

            // TODO -
            // Build Redis key pattern: complete:<event name>:*
            String keyPattern = KeyStorePrefix.CLAIM + ":" + eventName + ":*";

            // Get top completions matching the pattern, limited by configured number
            int numLeaderboard = configProperties.getApplication().getNumLeaderboard();
            List<ClaimRecord> claimRecords = tokenService.getClaimsByPattern(keyPattern, numLeaderboard);

            // Convert to leaderboard entries with only claimId and timestamp
            List<LeaderboardEntry> leaderboardEntries = new ArrayList<>(claimRecords.stream()
                .map(claimRecord -> new LeaderboardEntry(
                    AliasUtils.generateAlias(claimRecord.getClaimId()),
                    claimRecord.getTimestamp()
                ))
                .toList());

            // Add placeholder entries if there are fewer than the configured number
            int actualWinners = leaderboardEntries.size();
            if (actualWinners < numLeaderboard) {
                String currentTime = Instant.now().toString();
                for (int i = actualWinners; i < numLeaderboard; i++) {
                    // Create placeholder with alias "No winner yet <n>"
                    String placeholderAlias = "No winner yet - " + (i + 1);
                    leaderboardEntries.add(new LeaderboardEntry(placeholderAlias, currentTime));
                }
            }

            // Build HTML response using templates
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

                // Process entry template
                String entryHtml = leaderboardEntryTemplate
                    .replace("{{RANK}}", String.valueOf(rank++))
                    .replace("{{AVATAR_URL}}", robohashUrl)
                    .replace("{{COMPLETION_ID}}", entry.getId())
                    .replace("{{TIMESTAMP}}", formattedTimestamp);

                entriesHtml.append(entryHtml);
            }

            String formattedStartDate =
                DateFormatter.formatInstant(eventDetails.getStartDate(), eventDetails.getTimezone());
            String formattedEndDate =
                DateFormatter.formatInstant(eventDetails.getEndDate(), eventDetails.getTimezone());

            // Build event details HTML
            String eventDetailsHtml = String.format(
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

            // Extract base URL from request and encode it for safe use in QR code URL
            String encodedBaseUrl = WebClientUtils.getBaseUrl(request);
            // HTML-escape the QR code URL to prevent XSS
            String qrCodeURL = qrCodeBaseUrl + encodedBaseUrl;

            // Process main template
            String html = leaderboardHtmlTemplate
                .replace("{{CSS_CONTENT}}", leaderboardCssTemplate)
                .replace("{{EVENT_DETAILS}}", eventDetailsHtml)
                .replace("{{LEADERBOARD_ENTRIES}}", entriesHtml.toString());

            // Conditionally include QR code based on event configuration
            Boolean showQrCode = eventDetails.getLeaderboardQrCode();
            if (showQrCode == null || showQrCode) {
                // Default to true if not set, or if explicitly set to true
                html = html.replace("{{EVENT_QR_CODE_URL}}", qrCodeURL);
            } else {
                // Remove the entire QR code section from the template
                // Match the complete qr-code div including all nested content and the img tag
                html = html.replaceAll(
                    "(?s)\\s*<div class=\"qr-code\">.*?<img[^>]*>.*?</div>\\s*",
                    ""
                );
            }

            // Conditionally include meta refresh based on event configuration
            Integer refreshInterval = eventDetails.getLeaderboardRefresh();
            if (refreshInterval != null && refreshInterval > 0) {
                // Add meta refresh tag with the configured interval
                String metaRefresh = "<meta http-equiv=\"refresh\" content=\"" + refreshInterval + "\">";
                html = html.replace("{{META_REFRESH}}", metaRefresh);
            } else {
                // Remove the placeholder if refresh is disabled (0 or null)
                html = html.replace("{{META_REFRESH}}", "");
            }

            return ResponseEntity
                .status(HttpStatus.OK)
                .contentType(MediaType.TEXT_HTML)
                .body(html);

        } catch (InvalidEventException e) {
            // This will be handled by @ExceptionHandler method above
            throw e;
        } catch (Exception e) {
            log.error("Error retrieving leaderboard", e);
            // Return empty HTML page on error rather than failing
            String errorHtml = "<!DOCTYPE html>\n<html>\n<head>\n    <title>Leaderboard</title>\n</head>\n<body>\n    <h1>Leaderboard</h1>\n    <p>No completions found.</p>\n</body>\n</html>";
            return ResponseEntity
                .status(HttpStatus.OK)
                .contentType(MediaType.TEXT_HTML)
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

    /**
     * Global exception handler for InvalidEventException
     * Returns 400 Bad Request with event status and details if available
     */
    @ExceptionHandler(InvalidEventException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidEventException(InvalidEventException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", e.getMessage());
        response.put("eventStatus", e.getEventStatus());

        // Include event details if available
        if (e.getEventDetails() != null) {
            EventDetails details = e.getEventDetails();
            List<String> eventDetailsList = new ArrayList<>();
            eventDetailsList.add(
                "Start Date: " + DateFormatter.formatInstant(details.getStartDate(), details.getTimezone())
            );
            eventDetailsList.add(
                "End Date: " + DateFormatter.formatInstant(details.getEndDate(), details.getTimezone())
            );
            eventDetailsList.add("Timezone: " + details.getTimezone());
            eventDetailsList.add("Max Prizes: " + details.getMaxPrizes());
            eventDetailsList.add("Claimed Prizes: " + details.getClaimedPrizes());
            eventDetailsList.add("Terms and Conditions: " + details.getTermsAndConditionsUrl());
            eventDetailsList.add("Support: " + details.getSupportUrl());

            response.put("eventDetails", eventDetailsList);
        }

        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(VerificationException.class)
    public ResponseEntity<Map<String, Object>> handleVerificationException(VerificationException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", e.getMessage());
        return ResponseEntity.badRequest().body(response);
    }


    // Private methods for the complete endpoint verification process

    /**
     * Step 1: Validates the request and extracts the URL
     * @param request The complete submission request
     * @return The validated and trimmed verify URL
     * @throws VerificationException if URL is null, empty, or whitespace only
     */
    private String validateAndExtractUrl(CompleteSubmissionRequest request) throws VerificationException {
        if (request.getVerifyUrl() == null || request.getVerifyUrl().trim().isEmpty()) {
            throw new VerificationException("URL is required");
        }
        return request.getVerifyUrl().trim();
    }

    /**
     * Step 2: Validates the SCM provider and creates validation context
     * @param verifyUrl The URL to validate
     * @return SCMValidationContext containing the SCM provider and validation service
     * @throws VerificationException if SCM provider is unsupported or service unavailable
     */
    private SCMValidationContext validateSCMProvider(String verifyUrl) throws VerificationException {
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

    /**
     * Step 4: Validates that the user has not already won a prize
     * @param scm The SCM provider
     * @param scmUsername The username
     * @throws VerificationException if user has already won a prize
     */
    private void validateUserHasNotWonPrize(String key) throws VerificationException {
        if (tokenService.hasUserAlreadyWonPrize(key)) {
            throw new VerificationException("You have already won your prize. Each user can only win once.");
        }
    }

    /**
     * Step 5: Validates that the SCM account meets minimum age requirements
     * @param scmUserValidationService The SCM validation service
     * @param scmUsername The username
     * @throws VerificationException if account is not old enough
     */
    private void validateAccountAge(SCMUserValidation scmUserValidationService, String scmUsername) throws VerificationException {
        int minDays = configProperties.getApplication().getScmAccountMinDays();
        boolean isAccountOldEnough = scmUserValidationService.isAccountOldEnough(scmUsername, minDays);

        if (!isAccountOldEnough) {
            throw new VerificationException("SCM account is not old enough (minimum " + minDays + " days required)");
        }
    }

    /**
     * Step 6: Fetches content from the URL and validates it's available
     * @param scmUserValidationService The SCM validation service
     * @param verifyUrl The URL to fetch content from
     * @return The content as a string
     * @throws VerificationException if content cannot be retrieved
     */
    private String fetchAndValidateContent(SCMUserValidation scmUserValidationService, String verifyUrl) throws VerificationException {
        try {
            String content = scmUserValidationService.fetchContent(verifyUrl, configProperties.getApplication().getCompletionFileMaxSize());
            
            if (content == null) {
                throw new VerificationException("Failed to retrieve content from URL");
            }
            
            return content;
        } catch (Exception e) {
            throw new VerificationException("Failed to process URL: " + e.getMessage());
        }
    }

    /**
     * Step 7: Parses the content as JSON and extracts completion token, completion ID, and currency
     * @param content The content to parse
     * @return CompletionRecord containing completionId, completionToken, and currency
     * @throws VerificationException if JSON parsing fails or required fields are missing/invalid
     */
    private CompletionRecord parseAndExtractCompletionToken(String content) throws VerificationException {
        try {
            JsonNode contentNode = objectMapper.readTree(content);
            
            // Extract completionToken from JSON
            JsonNode completionTokenNode = contentNode.get("completionToken");
            if (completionTokenNode == null || completionTokenNode.isNull()) {
                throw new VerificationException("completionToken not found in content");
            }
            
            String completionToken = completionTokenNode.asText();
            if (completionToken == null || completionToken.trim().isEmpty()) {
                throw new VerificationException("completionToken is empty");
            }
            
            // Extract completionId from JSON
            JsonNode completionIdNode = contentNode.get("completionId");
            if (completionIdNode == null || completionIdNode.isNull()) {
                throw new VerificationException("completionId not found in content");
            }
            
            String completionId = completionIdNode.asText();
            if (completionId == null || completionId.trim().isEmpty()) {
                throw new VerificationException("completionId is empty");
            }

            // Extract currency from JSON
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
            throw e; // Re-throw verification exceptions as-is
        } catch (Exception e) {
            throw new VerificationException("Failed to parse content as JSON: " + e.getMessage());
        }
    }

    /**
     * Step 8: Validates that the currency is configured in EventDetails
     * @param completionRecord The completion record containing the currency
     * @param eventDetails The event details containing configured currencies
     * @throws VerificationException if currency is not configured
     */
    private void validateCurrency(CompletionRecord completionRecord, EventDetails eventDetails) throws VerificationException {
        if (eventDetails.getCurrencies() == null || eventDetails.getCurrencies().isEmpty()) {
            throw new VerificationException("No currencies configured for this event");
        }

        if (!eventDetails.getCurrencies().containsKey(completionRecord.currency())) {
            throw new VerificationException("Invalid currency: " + completionRecord.currency() +
                ". Supported currencies: " + String.join(", ", eventDetails.getCurrencies().keySet()));
        }
    }

    /**
     * Step 9: Validates the completion token (JWT signature and expiration)
     * @param completionToken The completion token to validate
     * @throws VerificationException if token is invalid or expired
     */
    private void validateCompletionToken(String completionToken) throws VerificationException {
        if (!tokenService.isTokenValid(completionToken)) {
            throw new VerificationException("Invalid or expired completion token");
        }
    }

    /**
     * Step 10: Verifies the completion token matches Redis using completionId from content
     * @param completionRecord The completion record containing completionId and completionToken
     * @throws VerificationException if validation fails
     */
    private void verifyTokenInRedis(CompletionRecord completionRecord) throws VerificationException {
        // Use the completionId from the JSON content to look up the stored token in Redis
        String storedToken = tokenService.getCompletionToken(completionRecord.completionId());
        if (storedToken == null) {
            throw new VerificationException("Completion token not found");
        }
        
        // Verify the stored token matches the provided token
        if (!storedToken.equals(completionRecord.completionToken())) {
            throw new VerificationException("Completion token mismatch");
        }
    }

    /**
     * Step 11: Orders an eGift card from eGifter and claims the prize
     * IMPORTANT: Prize is only claimed AFTER successful order to prevent prize count corruption
     * @param request The HTTP request
     * @param eventDetails The event details containing currency configuration
     * @param completionRecord The completion record containing the currency to use
     * @return The eGifter order response
     * @throws VerificationException if ordering fails
     */
    private EGifterOrdersResponse orderEGiftCard(
        HttpServletRequest request, EventDetails eventDetails, CompletionRecord completionRecord
    ) throws VerificationException {
        String poNumber = "PO-" + UUID.randomUUID().toString();
        EGifterOrdersRequest ordersRequest =
            EGifterOrdersRequest.oneRewardsChoiceCard(eventDetails, completionRecord.currency(), poNumber);

        EGifterOrdersResponse response;
        try {
            // First, attempt to create the order
            response = egifterService.createOrder(ordersRequest);
        } catch (Exception e) {
            log.error("Failed to order eGift card from eGifter", e);
            throw new VerificationException("Failed to order eGift card: " + e.getMessage());
        }

        return response;
    }

    /**
     * Step 12: Completes the verification process by storing prize record and cleaning up
     * @param completionKey The completion key for storing the prize record
     * @param verifyUrl The verification URL
     * @param completionId The completion ID
     * @param eGifterOrdersResponse The eGifter order response
     */
    private void completeVerification(
        String completionKey, String verifyUrl,
        String completionId, EGifterOrdersResponse eGifterOrdersResponse
    ) {

        // Store prize completion record in Redis
        tokenService.storePrizeCompletion(completionKey, verifyUrl, completionId, eGifterOrdersResponse);
        
        // Remove the completion token from Redis since it's been successfully used
        // TODO - remove?
        tokenService.removeCompletionToken(completionId);
    }

    /**
     * Context record for SCM validation containing the provider and service
     */
    private record SCMValidationContext(SCMUserValidation.SupportedSCM scm, SCMUserValidation scmUserValidationService) {}

    /**
     * Record containing completionId, completionToken, and currency extracted from JSON content
     */
    private record CompletionRecord(String completionId, String completionToken, String currency) {}

    /**
     * Custom exception for verification process failures
     */
    public static class VerificationException extends RuntimeException {
        public VerificationException(String message) {
            super(message);
        }
    }
}