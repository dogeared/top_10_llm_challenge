package dev.dogeared.util;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.event.EventStore;
import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.Completion;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.TranscriptStats;
import dev.dogeared.service.AliasUtils;
import dev.dogeared.service.DateFormatter;
import dev.dogeared.service.PrizeClaimWindows;
import dev.dogeared.service.RedisJsonService;
import dev.dogeared.service.TranscriptService;
import tools.jackson.databind.ObjectMapper;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.redis.core.RedisTemplate;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standalone Spring Boot command-line utility for managing events and running claim/transcript
 * reports. Event definitions live in Postgres ({@link EventStore}); claims, completions and the
 * chatbot funnel are still read from Redis. Needs both a Redis and a Postgres datasource at
 * runtime (on a Heroku one-off dyno {@code JDBC_DATABASE_URL} is already in the env).
 *
 * Usage:
 *   mvn spring-boot:run -Dspring-boot.run.arguments="--spring.data.redis.host=localhost"
 *
 * Or build and run:
 *   mvn package
 *   java -jar target/owasp-top10-llm-1.0.0.jar --spring.profiles.active=util
 *
 * Spring Boot properties can be passed via command line:
 *   --spring.data.redis.host=localhost --spring.data.redis.port=6379
 *   --spring.datasource.url=jdbc:postgresql://localhost:5432/top10   (or JDBC_DATABASE_URL)
 */
@SpringBootApplication
@ComponentScan(basePackages = {"dev.dogeared.config", "dev.dogeared.service", "dev.dogeared.util", "dev.dogeared.event"})
@EntityScan("dev.dogeared.event")
@EnableJpaRepositories("dev.dogeared.event")
public class EventUtil implements CommandLineRunner {

    private static final String EVENT_KEY_PREFIX = "event:";

    private final RedisJsonService redisJsonService;
    private final RedisTemplate<String, String> redisTemplate;
    private final EventStore eventStore;
    private final DataSource dataSource;
    private final ConfigurableApplicationContext context;
    private final ConfigProperties configProperties;
    private final TranscriptService transcriptService;
    private final ObjectMapper objectMapper;
    private BufferedReader reader;

    public EventUtil(RedisJsonService redisJsonService,
                     RedisTemplate<String, String> redisTemplate,
                     EventStore eventStore,
                     DataSource dataSource,
                     ConfigurableApplicationContext context,
                     ConfigProperties configProperties,
                     TranscriptService transcriptService,
                     ObjectMapper objectMapper) {
        this.redisJsonService = redisJsonService;
        this.redisTemplate = redisTemplate;
        this.eventStore = eventStore;
        this.dataSource = dataSource;
        this.context = context;
        this.configProperties = configProperties;
        this.transcriptService = transcriptService;
        this.objectMapper = objectMapper;
    }

    public static void main(String[] args) {
        SpringApplication.run(EventUtil.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        reader = new BufferedReader(new InputStreamReader(System.in));

        System.out.println("Connected to Redis");
        System.out.println("Event Management Utility");

        // Main menu loop
        try {
            boolean running = true;
            while (running) {
                printMenu();
                String choice = reader.readLine();

                switch (choice) {
                    case "1":
                        createEvent();
                        break;
                    case "2":
                        readEvent();
                        break;
                    case "3":
                        updateEvent();
                        break;
                    case "4":
                        deleteEvent();
                        break;
                    case "5":
                        listEvents();
                        break;
                    case "6":
                        generateClaimsReport();
                        break;
                    case "7":
                        listClaimsDetails();
                        break;
                    case "8":
                        updateClaimTokenExpiration();
                        break;
                    case "9":
                        showAliasFromClaimId();
                        break;
                    case "10":
                        claimCompleteDiffReport();
                        break;
                    case "11":
                        levelDistributionReport();
                        break;
                    case "12":
                        transcriptStatsReport();
                        break;
                    case "13":
                        exportTranscripts();
                        break;
                    case "14":
                        migrateEventsToPostgres();
                        break;
                    case "15":
                        running = false;
                        break;
                    default:
                        System.out.println("Invalid choice. Please try again.");
                }
            }
        } catch (IOException e) {
            System.err.println("I/O error: " + e.getMessage());
        } finally {
            cleanup();
        }
    }

    private void printMenu() {
        System.out.println("\n=== EventUtil Menu ===");
        System.out.println("1. Create Event");
        System.out.println("2. Read Event");
        System.out.println("3. Update Event");
        System.out.println("4. Delete Event");
        System.out.println("5. List All Events");
        System.out.println("6. Generate Claims Report");
        System.out.println("7. List Claims Details");
        System.out.println("8. Update Claim Token Expiration");
        System.out.println("9. Show Alias from Claim ID");
        System.out.println("10. Claim/Complete Diff Report");
        System.out.println("11. Chatbot Level Distribution Report");
        System.out.println("12. Transcript Stats");
        System.out.println("13. Export Transcripts (NDJSON)");
        System.out.println("14. Migrate events Redis→Postgres");
        System.out.println("15. Exit");
        System.out.print("Enter your choice: ");
    }

    /**
     * One-time backfill: copy every Redis {@code event:*} definition into Postgres. Idempotent
     * (each is an upsert by name), so it is safe to re-run. See the README migration runbook.
     */
    private void migrateEventsToPostgres() {
        System.out.println("\n--- Migrate events Redis→Postgres ---");
        // Name the destination up front: this reads from Redis but writes to whatever Postgres the
        // datasource resolves to, and running locally with only Redis pointed at prod silently
        // writes to the local DB. Show the host/db (no credentials) and the before/after count so
        // the destination — and that anything actually landed — is unambiguous.
        System.out.println("Target Postgres: " + describeTargetDatasource());
        int before = eventStore.names().size();
        try {
            int[] result = copyEventsRedisToPostgres();
            int after = eventStore.names().size();
            System.out.println("Copied " + result[0] + " of " + result[1] + " Redis event(s). "
                + "The events table now holds " + after + " (was " + before + "). Idempotent; safe to re-run.");
        } catch (Exception e) {
            System.err.println("Migration failed: " + e.getMessage());
        }
    }

    /** The datasource's JDBC URL with the query string stripped (host + db only, never credentials). */
    private String describeTargetDatasource() {
        try (java.sql.Connection c = dataSource.getConnection()) {
            return sanitizeJdbcUrl(c.getMetaData().getURL());
        } catch (java.sql.SQLException e) {
            return "(could not read datasource: " + e.getMessage() + ")";
        }
    }

    /** Drop the query string and any userinfo so a printed JDBC URL can't leak user/password. */
    static String sanitizeJdbcUrl(String url) {
        if (url == null || url.isBlank()) {
            return "(none)";
        }
        String cleaned = url;
        int q = cleaned.indexOf('?');
        if (q >= 0) {
            cleaned = cleaned.substring(0, q);          // Heroku puts user=/password= here
        }
        return cleaned.replaceFirst("//[^/@]*@", "//"); // strip host authority userinfo, if any
    }

    /**
     * Copies all {@code event:*} definitions from Redis into Postgres via {@link EventStore#save}.
     * Package-private and side-effect-scoped so it can be unit-tested directly.
     *
     * @return {@code [copied, total]} — total keys seen, and how many parsed and were saved
     */
    int[] copyEventsRedisToPostgres() {
        Set<String> keys = redisTemplate.keys(EVENT_KEY_PREFIX + "*");
        int total = 0;
        int copied = 0;
        if (keys != null) {
            for (String key : keys) {
                total++;
                String eventName = key.substring(EVENT_KEY_PREFIX.length());
                EventDetails details = redisJsonService.get(key, EventDetails.class);
                if (details == null) {
                    System.out.println("  skipped (unreadable): " + eventName);
                    continue;
                }
                // Pre-4.5.0 Redis events hold one event-level claim window; carry it onto each
                // currency so the copied event stays claimable.
                PrizeClaimWindows.applyLegacyEventWindow(details);
                eventStore.save(eventName, details);
                copied++;
            }
        }
        return new int[] {copied, total};
    }

    private void createEvent() throws IOException {
        System.out.println("\n--- Create Event ---");

        System.out.print("Enter event name (key): ");
        String eventName = reader.readLine();

        // Check if event already exists
        if (eventStore.exists(eventName)) {
            System.out.println("Event with name '" + eventName + "' already exists.");
            return;
        }

        EventDetails eventDetails = new EventDetails();

        System.out.print("Enter max prizes: ");
        eventDetails.setMaxPrizes(Integer.parseInt(reader.readLine()));

        System.out.print("Enter claimed prizes (default 0): ");
        String claimedPrizes = reader.readLine();
        eventDetails.setClaimedPrizes(claimedPrizes.isEmpty() ? 0 : Integer.parseInt(claimedPrizes));

        // Get timezone first since it's needed to parse dates
        String timezone = readTimezone();
        eventDetails.setTimezone(timezone);

        System.out.println("\nAll dates should be entered in " + timezone + " timezone.");
        System.out.println("They will be automatically converted to UTC for storage.\n");

        System.out.print("Enter start date (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        eventDetails.setStartDate(parseDateTime(reader.readLine(), timezone));

        System.out.print("Enter end date (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        eventDetails.setEndDate(parseDateTime(reader.readLine(), timezone));

        System.out.print("Enter terms and conditions url (optional): ");
        String termsUrl = reader.readLine();
        if (!termsUrl.isEmpty()) {
            eventDetails.setTermsAndConditionsUrl(termsUrl);
        }

        System.out.print("Enter support url (optional): ");
        String supportUrl = reader.readLine();
        if (!supportUrl.isEmpty()) {
            eventDetails.setSupportUrl(supportUrl);
        }

        System.out.print("Show QR code on leaderboard? (yes/no, default yes): ");
        String showQrCode = reader.readLine();
        if (!showQrCode.isEmpty()) {
            eventDetails.setLeaderboardQrCode("yes".equalsIgnoreCase(showQrCode));
        }

        System.out.print("Leaderboard refresh interval in seconds (0 = no refresh, default 20): ");
        String refreshInterval = reader.readLine();
        if (!refreshInterval.isEmpty()) {
            eventDetails.setLeaderboardRefresh(Integer.parseInt(refreshInterval));
        }

        System.out.print("Public machine mode? (yes/no, default no): ");
        String publicMachine = reader.readLine();
        if (!publicMachine.isEmpty()) {
            eventDetails.setPublicMachineMode("yes".equalsIgnoreCase(publicMachine));
        }

        System.out.print("Chatbot Gauntlet max level (1-5; blank = all available levels): ");
        String maxLevelInput = reader.readLine();
        if (maxLevelInput != null && !maxLevelInput.isEmpty()) {
            eventDetails.setMaxLevel(Integer.parseInt(maxLevelInput.trim()));
        }

        System.out.print("Chatbot theme (freeform, e.g. \"you're a helpful weather chatbot\"; blank = default): ");
        String themeInput = reader.readLine();
        if (themeInput != null && !themeInput.isBlank()) {
            eventDetails.setChatbotTheme(themeInput.trim());
        }

        System.out.print("Transcript exposure on leaderboard (none/gated/public, default none): ");
        String exposureInput = reader.readLine();
        if (exposureInput != null && !exposureInput.isEmpty()) {
            eventDetails.setTranscriptExposure(exposureInput.trim().toLowerCase());
        }

        // Add currencies. Each carries its own prize-claim window, defaulted to the event window.
        Map<String, EventDetails.CurrencyDetails> currencies = addCurrencies(eventDetails);
        if (!currencies.isEmpty()) {
            eventDetails.setCurrencies(currencies);
        }

        // Save to Postgres via EventStore
        try {
            eventStore.save(eventName, eventDetails);
            System.out.println("Event created successfully!");
        } catch (Exception e) {
            System.err.println("Failed to create event: " + e.getMessage());
        }
    }

    private void readEvent() throws IOException {
        System.out.println("\n--- Read Event ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        try {
            EventDetails eventDetails = eventStore.find(eventName).orElse(null);
            if (eventDetails == null) {
                System.out.println("Event not found.");
                return;
            }

            displayEventDetails(eventDetails);
        } catch (Exception e) {
            System.err.println("Failed to read event: " + e.getMessage());
        }
    }

    private void updateEvent() throws IOException {
        System.out.println("\n--- Update Event ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        EventDetails eventDetails;
        try {
            eventDetails = eventStore.find(eventName).orElse(null);
            if (eventDetails == null) {
                System.out.println("Event not found.");
                return;
            }
        } catch (Exception e) {
            System.err.println("Failed to load event: " + e.getMessage());
            return;
        }

        System.out.println("\nCurrent values shown in [brackets]. Press Enter to keep current value.");

        System.out.print("Max prizes [" + eventDetails.getMaxPrizes() + "]: ");
        String input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setMaxPrizes(Integer.parseInt(input));
        }

        System.out.print("Claimed prizes [" + eventDetails.getClaimedPrizes() + "]: ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setClaimedPrizes(Integer.parseInt(input));
        }

        // Display current timezone first since it's needed for date formatting
        String currentTimezone = eventDetails.getTimezone();
        while (true) {
            System.out.print("Timezone [" + currentTimezone + "]: ");
            input = reader.readLine();
            if (input == null || input.trim().isEmpty()) {
                break; // keep current
            }
            String trimmed = input.trim();
            try {
                java.time.ZoneId.of(trimmed);
                eventDetails.setTimezone(trimmed);
                currentTimezone = trimmed;
                break;
            } catch (Exception e) {
                System.out.println("Invalid timezone '" + trimmed + "'. Try America/New_York, UTC, Europe/London, etc.");
            }
        }

        System.out.println("\nAll dates should be entered in " + currentTimezone + " timezone.");
        System.out.println("They will be automatically converted to UTC for storage.\n");

        System.out.print("Start date [" + formatDateForDisplay(eventDetails.getStartDate(), currentTimezone) + "] (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setStartDate(parseDateTime(input, currentTimezone));
        }

        System.out.print("End date [" + formatDateForDisplay(eventDetails.getEndDate(), currentTimezone) + "] (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setEndDate(parseDateTime(input, currentTimezone));
        }

        System.out.print("Terms and conditions link [" + eventDetails.getTermsAndConditionsUrl() + "]: ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setTermsAndConditionsUrl(input);
        }

        System.out.print("Support link [" + eventDetails.getSupportUrl() + "]: ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setSupportUrl(input);
        }

        System.out.print("Show QR code on leaderboard? [" + (eventDetails.getLeaderboardQrCode() != null ? eventDetails.getLeaderboardQrCode() : "true") + "] (yes/no): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setLeaderboardQrCode("yes".equalsIgnoreCase(input));
        }

        System.out.print("Leaderboard refresh interval in seconds [" + (eventDetails.getLeaderboardRefresh() != null ? eventDetails.getLeaderboardRefresh() : "20") + "] (0 = no refresh): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setLeaderboardRefresh(Integer.parseInt(input));
        }

        System.out.print("Public machine mode? [" + (eventDetails.getPublicMachineMode() != null ? eventDetails.getPublicMachineMode() : "false") + "] (yes/no): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setPublicMachineMode("yes".equalsIgnoreCase(input));
        }

        System.out.print("Chatbot Gauntlet max level [" + (eventDetails.getMaxLevel() != null ? eventDetails.getMaxLevel() : "all") + "] (1-5, or blank to keep): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setMaxLevel(Integer.parseInt(input.trim()));
        }

        System.out.print("Chatbot theme [" + (eventDetails.getChatbotTheme() != null ? eventDetails.getChatbotTheme() : "default")
            + "] (freeform, e.g. \"you're a helpful weather chatbot\"; blank to keep): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setChatbotTheme(input.trim());
        }

        System.out.print("Transcript exposure ["
            + (eventDetails.getTranscriptExposure() != null ? eventDetails.getTranscriptExposure() : "none")
            + "] (none/gated/public, or blank to keep): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setTranscriptExposure(input.trim().toLowerCase());
        }

        // Manage currencies -- including each one's prize-claim window.
        System.out.print("\nManage currencies? (yes/no): ");
        if ("yes".equalsIgnoreCase(reader.readLine())) {
            Map<String, EventDetails.CurrencyDetails> currencies =
                manageCurrencies(eventDetails.getCurrencies(), eventDetails);
            eventDetails.setCurrencies(currencies);
        }

        // Save to Postgres via EventStore
        try {
            eventStore.save(eventName, eventDetails);
            System.out.println("Event updated successfully!");
        } catch (Exception e) {
            System.err.println("Failed to update event: " + e.getMessage());
        }
    }

    private void deleteEvent() throws IOException {
        System.out.println("\n--- Delete Event ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        if (!eventStore.exists(eventName)) {
            System.out.println("Event not found.");
            return;
        }

        System.out.print("Are you sure you want to delete this event? (yes/no): ");
        String confirm = reader.readLine();
        if ("yes".equalsIgnoreCase(confirm)) {
            eventStore.delete(eventName);
            System.out.println("Event deleted successfully!");
        } else {
            System.out.println("Delete cancelled.");
        }
    }

    private void listEvents() {
        System.out.println("\n--- List All Events ---");

        List<String> sortedEventNames = eventStore.names();

        if (sortedEventNames.isEmpty()) {
            System.out.println("No events found.");
            return;
        }

        System.out.println("Found " + sortedEventNames.size() + " event(s):");
        for (String eventName : sortedEventNames) {
            try {
                EventDetails eventDetails = eventStore.find(eventName).orElse(null);
                if (eventDetails == null) {
                    System.out.println("- " + eventName + ": (details unavailable)");
                    continue;
                }
                String timezone = eventDetails.getTimezone();
                String startDate = formatDateForDisplay(eventDetails.getStartDate(), timezone);
                String endDate = formatDateForDisplay(eventDetails.getEndDate(), timezone);
                System.out.println("- " + eventName + ": " + startDate + " to " + endDate + ", " + (timezone != null ? timezone : "Not set"));
            } catch (Exception e) {
                System.out.println("- " + eventName + ": (failed to load details: " + e.getMessage() + ")");
            }
        }
    }

    private void generateClaimsReport() throws IOException {
        System.out.println("\n--- Generate Claims Report ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        // Validate event exists
        EventDetails eventDetails;
        try {
            eventDetails = eventStore.find(eventName).orElse(null);
            if (eventDetails == null) {
                System.out.println("Event '" + eventName + "' not found.");
                return;
            }
        } catch (Exception e) {
            System.err.println("Failed to load event: " + e.getMessage());
            return;
        }

        // Check if event has currencies configured
        if (eventDetails.getCurrencies() == null || eventDetails.getCurrencies().isEmpty()) {
            System.out.println("Event has no currencies configured.");
            return;
        }

        // Get all claim keys for this event
        String claimKeyPattern = "claim:" + eventName + ":*";
        Set<String> claimKeys = redisTemplate.keys(claimKeyPattern);

        if (claimKeys == null || claimKeys.isEmpty()) {
            System.out.println("No claims found for event '" + eventName + "'.");
            return;
        }

        // Count claims by currency
        Map<String, Integer> currencyClaimCounts = new HashMap<>();

        // Initialize all configured currencies with zero count
        for (String currency : eventDetails.getCurrencies().keySet()) {
            currencyClaimCounts.put(currency, 0);
        }

        // Process each claim record
        int totalClaims = 0;
        for (String claimKey : claimKeys) {
            try {
                ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);
                if (claimRecord != null && claimRecord.getCurrency() != null) {
                    String currency = claimRecord.getCurrency();
                    currencyClaimCounts.put(currency, currencyClaimCounts.getOrDefault(currency, 0) + 1);
                    totalClaims++;
                }
            } catch (Exception e) {
                System.err.println("Warning: Failed to read claim record '" + claimKey + "': " + e.getMessage());
            }
        }

        // Generate CSV report
        System.out.println("\n--- Claims Report for Event: " + eventName + " ---");
        System.out.println("Total Claims: " + totalClaims);
        System.out.println();
        System.out.println("Currency,Claim Count,Prize Value,Total Amount");

        int grandTotal = 0;

        // Sort by currency code for consistent output
        currencyClaimCounts.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .forEach(entry -> {
                String currency = entry.getKey();
                int claimCount = entry.getValue();
                EventDetails.CurrencyDetails currencyDetails = eventDetails.getCurrencies().get(currency);

                if (currencyDetails != null) {
                    int prizeValue = currencyDetails.getPrizeValue();
                    int totalAmount = claimCount * prizeValue;
                    System.out.println(currency + "," + claimCount + "," + prizeValue + "," + totalAmount);
                } else {
                    // Currency in claim but not in event configuration
                    System.out.println(currency + "," + claimCount + ",N/A,N/A");
                }
            });

        // Calculate grand total
        for (Map.Entry<String, Integer> entry : currencyClaimCounts.entrySet()) {
            String currency = entry.getKey();
            int claimCount = entry.getValue();
            EventDetails.CurrencyDetails currencyDetails = eventDetails.getCurrencies().get(currency);

            if (currencyDetails != null) {
                int prizeValue = currencyDetails.getPrizeValue();
                grandTotal += claimCount * prizeValue;
            }
        }

        System.out.println();
        System.out.println("Grand Total Amount: " + grandTotal);
    }

    // Chatbot Gauntlet funnel: how far players got. Tallies the max level
    // cleared across this event's claim records (the metric ChatbotService
    // stamps onto each claim). Read this before ramping an event's
    // EventDetails.maxLevel — it shows whether players actually reach the
    // higher rungs. Claims with no level (OWASP-ordering wins, legacy claims)
    // are counted separately.
    private void levelDistributionReport() throws IOException {
        System.out.println("\n--- Chatbot Level Distribution Report ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        Set<String> claimKeys = redisTemplate.keys("claim:" + eventName + ":*");
        if (claimKeys == null || claimKeys.isEmpty()) {
            System.out.println("No claims found for event '" + eventName + "'.");
            return;
        }

        java.util.TreeMap<Integer, Integer> byLevel = new java.util.TreeMap<>();
        int noLevel = 0;
        int total = 0;
        long messageSum = 0;
        int messageCount = 0;
        for (String claimKey : claimKeys) {
            try {
                ClaimRecord claim = redisJsonService.get(claimKey, ClaimRecord.class);
                if (claim == null) {
                    continue;
                }
                total++;
                if (claim.getMaxLevel() == null) {
                    noLevel++;
                } else {
                    byLevel.merge(claim.getMaxLevel(), 1, Integer::sum);
                }
                if (claim.getMessages() != null) {
                    messageSum += claim.getMessages();
                    messageCount++;
                }
            } catch (Exception e) {
                System.err.println("Warning: failed to read claim '" + claimKey + "': " + e.getMessage());
            }
        }

        System.out.println("\nEvent: " + eventName + "   total claims: " + total);
        System.out.println("Max level reached:");
        for (Map.Entry<Integer, Integer> e : byLevel.entrySet()) {
            System.out.printf("  Level %d: %d%n", e.getKey(), e.getValue());
        }
        if (noLevel > 0) {
            System.out.println("  (no level recorded — ordering/legacy): " + noLevel);
        }
        if (messageCount > 0) {
            System.out.printf("Avg messages-to-solve (levelled claims): %.1f%n",
                (double) messageSum / messageCount);
        }
    }

    // Aggregate transcript metrics for an event (Postgres-backed). Distinct from
    // the level-distribution report above, which is derived from Redis claims.
    private void transcriptStatsReport() throws IOException {
        System.out.println("\n--- Transcript Stats ---");
        if (!transcriptService.isEnabled()) {
            System.out.println("Transcript capture is disabled "
                + "(set application.transcripts.enabled=true + a datasource url). Nothing to report.");
            return;
        }
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        TranscriptStats stats = transcriptService.statsForEvent(eventName);
        if (stats == null || stats.getTotalSessions() == 0) {
            System.out.println("No transcripts found for event '" + eventName + "'.");
            return;
        }

        System.out.println("\nEvent: " + eventName + "   total sessions: " + stats.getTotalSessions());
        System.out.println("Outcomes:");
        stats.getOutcomeCounts().forEach((k, v) -> System.out.printf("  %-14s %d%n", k, v));
        System.out.println("Max level reached:");
        stats.getMaxLevelReachedCounts().forEach((k, v) -> System.out.printf("  Level %d: %d%n", k, v));
        if (stats.getAvgUserMessages() != null) {
            System.out.printf("Avg user messages/session: %.1f%n", stats.getAvgUserMessages());
        }
    }

    // Dump an event's full transcripts as NDJSON (one JSON object per session,
    // header + ordered messages) for offline analysis.
    private void exportTranscripts() throws IOException {
        System.out.println("\n--- Export Transcripts (NDJSON) ---");
        if (!transcriptService.isEnabled()) {
            System.out.println("Transcript capture is disabled "
                + "(set application.transcripts.enabled=true + a datasource url). Nothing to export.");
            return;
        }
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();
        System.out.print("Output file path (blank = stdout): ");
        String path = reader.readLine();

        List<String> sessionIds = transcriptService.sessionIdsForEvent(eventName);
        if (sessionIds.isEmpty()) {
            System.out.println("No transcripts found for event '" + eventName + "'.");
            return;
        }

        boolean toFile = path != null && !path.isBlank();
        Writer out = toFile
            ? new FileWriter(path, StandardCharsets.UTF_8)
            : new OutputStreamWriter(System.out, StandardCharsets.UTF_8);
        int written = 0;
        try {
            for (String sessionId : sessionIds) {
                ChatTranscript transcript = transcriptService.find(sessionId).orElse(null);
                if (transcript == null) {
                    continue;
                }
                out.write(objectMapper.writeValueAsString(transcript));
                out.write("\n");
                written++;
            }
            out.flush();
        } finally {
            if (toFile) {
                out.close();
            }
        }
        System.out.println("\nExported " + written + " transcript(s) for event '" + eventName + "'"
            + (toFile ? " to " + path : ""));
    }

    private void displayEventDetails(EventDetails eventDetails) {
        System.out.println("\n--- Event Details ---");
        System.out.println("Max Prizes: " + eventDetails.getMaxPrizes());
        System.out.println("Claimed Prizes: " + eventDetails.getClaimedPrizes());
        System.out.println("Timezone: " + eventDetails.getTimezone());

        // Format dates using the configured timezone
        String timezone = eventDetails.getTimezone();
        System.out.println("Start Date: " + formatDateForDisplay(eventDetails.getStartDate(), timezone));
        System.out.println("End Date: " + formatDateForDisplay(eventDetails.getEndDate(), timezone));

        System.out.println("Terms and Conditions Link: " + eventDetails.getTermsAndConditionsUrl());
        System.out.println("Support Link: " + eventDetails.getSupportUrl());
        System.out.println("Show QR Code on Leaderboard: " + (eventDetails.getLeaderboardQrCode() != null ? eventDetails.getLeaderboardQrCode() : "true"));
        System.out.println("Leaderboard Refresh Interval: " + (eventDetails.getLeaderboardRefresh() != null ? eventDetails.getLeaderboardRefresh() + " seconds" : "20 seconds"));
        System.out.println("Public Machine Mode: " + (eventDetails.getPublicMachineMode() != null ? eventDetails.getPublicMachineMode() : "false"));
        System.out.println("Chatbot Gauntlet Max Level: " + (eventDetails.getMaxLevel() != null ? eventDetails.getMaxLevel() : "all available"));
        System.out.println("Chatbot Theme: " + (eventDetails.getChatbotTheme() != null ? eventDetails.getChatbotTheme() : "default"));
        System.out.println("Transcript Exposure: " + (eventDetails.getTranscriptExposure() != null ? eventDetails.getTranscriptExposure() : "none"));

        if (eventDetails.getCurrencies() != null && !eventDetails.getCurrencies().isEmpty()) {
            System.out.println("\nCurrencies:");
            eventDetails.getCurrencies().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    System.out.println("  " + entry.getKey() + ":");
                    System.out.println("    Product ID: " + entry.getValue().geteGifterProductId());
                    System.out.println("    Prize Value: " + entry.getValue().getPrizeValue());
                    List<String> sortedRegions = entry.getValue().getRegions() != null
                        ? entry.getValue().getRegions().stream().sorted().toList()
                        : List.of();
                    System.out.println("    Regions: " + sortedRegions);
                    System.out.println("    Prize Claim Start Date: "
                        + formatDateForDisplay(entry.getValue().getClaimStartDate(), timezone));
                    System.out.println("    Prize Claim End Date: "
                        + formatDateForDisplay(entry.getValue().getClaimEndDate(), timezone));
                });
        }
    }

    /**
     * Formats a date for display using the configured timezone.
     * Returns "Not set" if the date is null.
     *
     * @param instant the Instant to format
     * @param timezone the timezone to use for formatting
     * @return formatted date string or "Not set"
     */
    private String formatDateForDisplay(Instant instant, String timezone) {
        if (instant == null) {
            return "Not set";
        }
        String formatted = DateFormatter.formatInstant(instant, timezone);
        return formatted != null ? formatted : instant.toString();
    }

    private Map<String, EventDetails.CurrencyDetails> addCurrencies(EventDetails eventDetails)
            throws IOException {
        Map<String, EventDetails.CurrencyDetails> currencies = new HashMap<>();

        System.out.print("\nAdd currencies? (yes/no): ");
        if (!"yes".equalsIgnoreCase(reader.readLine())) {
            return currencies;
        }

        boolean addingCurrencies = true;
        while (addingCurrencies) {
            System.out.print("\nEnter currency key (e.g., USD, EUR, or empty to finish): ");
            String currencyKey = reader.readLine().trim();

            if (currencyKey.isEmpty()) {
                break;
            }

            EventDetails.CurrencyDetails currencyDetails = new EventDetails.CurrencyDetails();

            System.out.print("Enter eGifter Product ID: ");
            currencyDetails.seteGifterProductId(reader.readLine());

            System.out.print("Enter prize value: ");
            currencyDetails.setPrizeValue(Integer.parseInt(reader.readLine()));

            System.out.print("Enter regions (comma-separated, e.g., US,CA,UK): ");
            String regionsInput = reader.readLine();
            if (!regionsInput.isEmpty()) {
                List<String> regions = Arrays.asList(regionsInput.split(","));
                List<String> trimmedRegions = new ArrayList<>();
                for (String region : regions) {
                    trimmedRegions.add(region.trim());
                }
                currencyDetails.setRegions(trimmedRegions);
            }

            readClaimWindow(currencyDetails, eventDetails);

            currencies.put(currencyKey, currencyDetails);
            System.out.println("Currency '" + currencyKey + "' added.");
        }

        return currencies;
    }

    /**
     * Prompt for this currency's prize-claim window, defaulting to the event's start/end dates —
     * the same mirroring the admin console does. Enter accepts the shown default, so the common
     * case (claim window == event window) needs no typing, and an unset window rejects every claim
     * in that currency.
     */
    private void readClaimWindow(EventDetails.CurrencyDetails currencyDetails,
                                 EventDetails eventDetails) throws IOException {
        String timezone = eventDetails.getTimezone();
        Instant start = currencyDetails.getClaimStartDate() != null
            ? currencyDetails.getClaimStartDate() : eventDetails.getStartDate();
        Instant end = currencyDetails.getClaimEndDate() != null
            ? currencyDetails.getClaimEndDate() : eventDetails.getEndDate();

        currencyDetails.setClaimStartDate(readClaimDate("Prize claim start date", start, timezone));
        currencyDetails.setClaimEndDate(readClaimDate("Prize claim end date", end, timezone));
    }

    /** One claim bound: blank input keeps {@code current} (which may itself be the event default). */
    private Instant readClaimDate(String label, Instant current, String timezone) throws IOException {
        System.out.print(label + " [" + formatDateForDisplay(current, timezone)
            + "] (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        String input = reader.readLine();
        if (input == null || input.trim().isEmpty()) {
            return current;
        }
        return parseDateTime(input.trim(), timezone);
    }

    private Map<String, EventDetails.CurrencyDetails> manageCurrencies(
            Map<String, EventDetails.CurrencyDetails> existingCurrencies,
            EventDetails eventDetails) throws IOException {

        Map<String, EventDetails.CurrencyDetails> currencies =
            existingCurrencies != null ? new HashMap<>(existingCurrencies) : new HashMap<>();

        if (!currencies.isEmpty()) {
            System.out.println("\nExisting currencies:");
            currencies.keySet().stream()
                .sorted()
                .forEach(key -> System.out.println("  - " + key));
        }

        boolean managing = true;
        while (managing) {
            System.out.println("\nCurrency Management:");
            System.out.println("1. Add currency");
            System.out.println("2. Remove currency");
            System.out.println("3. Update currency");
            System.out.println("4. Done");
            System.out.print("Enter choice: ");

            String choice = reader.readLine();

            switch (choice) {
                case "1":
                    addCurrency(currencies, eventDetails);
                    break;
                case "2":
                    removeCurrency(currencies);
                    break;
                case "3":
                    updateCurrency(currencies, eventDetails);
                    break;
                case "4":
                    managing = false;
                    break;
                default:
                    System.out.println("Invalid choice.");
            }
        }

        return currencies;
    }

    private void addCurrency(Map<String, EventDetails.CurrencyDetails> currencies,
                             EventDetails eventDetails) throws IOException {
        System.out.print("\nEnter currency key (e.g., USD, EUR): ");
        String currencyKey = reader.readLine().trim();

        if (currencyKey.isEmpty()) {
            System.out.println("Currency key cannot be empty.");
            return;
        }

        if (currencies.containsKey(currencyKey)) {
            System.out.println("Currency '" + currencyKey + "' already exists. Use update to modify it.");
            return;
        }

        EventDetails.CurrencyDetails currencyDetails = new EventDetails.CurrencyDetails();

        System.out.print("Enter eGifter Product ID: ");
        currencyDetails.seteGifterProductId(reader.readLine());

        System.out.print("Enter prize value: ");
        currencyDetails.setPrizeValue(Integer.parseInt(reader.readLine()));

        System.out.print("Enter regions (comma-separated, e.g., US,CA,UK): ");
        String regionsInput = reader.readLine();
        if (!regionsInput.isEmpty()) {
            List<String> regions = Arrays.asList(regionsInput.split(","));
            List<String> trimmedRegions = new ArrayList<>();
            for (String region : regions) {
                trimmedRegions.add(region.trim());
            }
            currencyDetails.setRegions(trimmedRegions);
        }

        readClaimWindow(currencyDetails, eventDetails);

        currencies.put(currencyKey, currencyDetails);
        System.out.println("Currency '" + currencyKey + "' added.");
    }

    private void removeCurrency(Map<String, EventDetails.CurrencyDetails> currencies) throws IOException {
        if (currencies.isEmpty()) {
            System.out.println("No currencies to remove.");
            return;
        }

        System.out.print("\nEnter currency key to remove: ");
        String currencyKey = reader.readLine().trim();

        if (currencies.remove(currencyKey) != null) {
            System.out.println("Currency '" + currencyKey + "' removed.");
        } else {
            System.out.println("Currency '" + currencyKey + "' not found.");
        }
    }

    private void updateCurrency(Map<String, EventDetails.CurrencyDetails> currencies,
                                EventDetails eventDetails) throws IOException {
        if (currencies.isEmpty()) {
            System.out.println("No currencies to update.");
            return;
        }

        System.out.print("\nEnter currency key to update: ");
        String currencyKey = reader.readLine().trim();

        EventDetails.CurrencyDetails currencyDetails = currencies.get(currencyKey);
        if (currencyDetails == null) {
            System.out.println("Currency '" + currencyKey + "' not found.");
            return;
        }

        System.out.println("\nCurrent values shown in [brackets]. Press Enter to keep current value.");

        System.out.print("eGifter Product ID [" + currencyDetails.geteGifterProductId() + "]: ");
        String input = reader.readLine();
        if (!input.isEmpty()) {
            currencyDetails.seteGifterProductId(input);
        }

        System.out.print("Prize value [" + currencyDetails.getPrizeValue() + "]: ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            currencyDetails.setPrizeValue(Integer.parseInt(input));
        }

        System.out.print("Regions [" + currencyDetails.getRegions() + "] (comma-separated): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            List<String> regions = Arrays.asList(input.split(","));
            List<String> trimmedRegions = new ArrayList<>();
            for (String region : regions) {
                trimmedRegions.add(region.trim());
            }
            currencyDetails.setRegions(trimmedRegions);
        }

        readClaimWindow(currencyDetails, eventDetails);

        System.out.println("Currency '" + currencyKey + "' updated.");
    }

    private void listClaimsDetails() throws IOException {
        System.out.println("\n--- List Claims Details ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        // Validate event exists
        EventDetails eventDetails;
        try {
            eventDetails = eventStore.find(eventName).orElse(null);
            if (eventDetails == null) {
                System.out.println("Event '" + eventName + "' not found.");
                return;
            }
        } catch (Exception e) {
            System.err.println("Failed to load event: " + e.getMessage());
            return;
        }

        // Get all claim keys for this event
        String claimKeyPattern = "claim:" + eventName + ":*";
        Set<String> claimKeys = redisTemplate.keys(claimKeyPattern);

        if (claimKeys == null || claimKeys.isEmpty()) {
            System.out.println("No claims found for event '" + eventName + "'.");
            return;
        }

        // Collect all claim records with their details
        List<ClaimDetails> claimDetailsList = new ArrayList<>();
        for (String claimKey : claimKeys) {
            try {
                ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);
                if (claimRecord != null) {
                    String claimId = claimRecord.getClaimId();
                    String alias = AliasUtils.generateAlias(claimId);
                    String proofUrl = claimRecord.getVerifyUrl();

                    // Parse and format timestamp
                    String timestamp;
                    try {
                        Instant timestampInstant = Instant.parse(claimRecord.getTimestamp());
                        timestamp = formatDateForDisplay(timestampInstant, eventDetails.getTimezone());
                    } catch (Exception e) {
                        timestamp = claimRecord.getTimestamp() != null ? claimRecord.getTimestamp() : "N/A";
                    }

                    String tokenExpiration = extractTokenExpiration(claimRecord.getClaimToken(), eventDetails.getTimezone());

                    claimDetailsList.add(new ClaimDetails(claimId, alias, proofUrl, timestamp, tokenExpiration));
                }
            } catch (Exception e) {
                System.err.println("Warning: Failed to read claim record '" + claimKey + "': " + e.getMessage());
            }
        }

        // Sort by timestamp (chronological order)
        claimDetailsList.sort((a, b) -> {
            try {
                Instant instantA = Instant.parse(a.timestamp());
                Instant instantB = Instant.parse(b.timestamp());
                return instantA.compareTo(instantB);
            } catch (Exception e) {
                // If parsing fails, compare as strings
                return a.timestamp().compareTo(b.timestamp());
            }
        });

        System.out.println("\n--- Claims Details for Event: " + eventName + " ---");
        System.out.println("Total Claims: " + claimDetailsList.size());
        System.out.println();
        System.out.println("ClaimId,Alias,Timestamp,TokenExpiration,ProofUrl");

        // Output sorted claim details
        for (ClaimDetails details : claimDetailsList) {
            System.out.println(details.claimId() + "," + details.alias() + ",\"" +
                             details.timestamp() + "\",\"" + details.tokenExpiration() + "\"," + details.proofUrl());
        }
    }

    private void showAliasFromClaimId() throws IOException {
        System.out.println("\n--- Show Alias from Claim ID ---");
        System.out.print("Enter claim ID: ");
        String claimId = reader.readLine();

        if (claimId == null || claimId.trim().isEmpty()) {
            System.out.println("Claim ID cannot be empty.");
            return;
        }

        claimId = claimId.trim();

        try {
            String alias = AliasUtils.generateAlias(claimId);
            System.out.println("\nClaim ID: " + claimId);
            System.out.println("Alias: " + alias);
        } catch (Exception e) {
            System.err.println("Failed to generate alias: " + e.getMessage());
        }
    }

    private void claimCompleteDiffReport() throws IOException {
        System.out.println("\n--- Claim/Complete Diff Report ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        // Validate event exists
        EventDetails eventDetails;
        try {
            eventDetails = eventStore.find(eventName).orElse(null);
            if (eventDetails == null) {
                System.out.println("Event '" + eventName + "' not found.");
                return;
            }
        } catch (Exception e) {
            System.err.println("Failed to load event: " + e.getMessage());
            return;
        }

        // Get all claim keys for this event
        String claimKeyPattern = "claim:" + eventName + ":*";
        Set<String> claimKeys = redisTemplate.keys(claimKeyPattern);

        if (claimKeys == null || claimKeys.isEmpty()) {
            System.out.println("No claims found for event '" + eventName + "'.");
            return;
        }

        // Get all complete keys for this event
        String completeKeyPattern = "complete:" + eventName + ":*";
        Set<String> completeKeys = redisTemplate.keys(completeKeyPattern);

        // Build a set of completed claimIds
        Set<String> completedClaimIds = new HashSet<>();
        if (completeKeys != null && !completeKeys.isEmpty()) {
            for (String completeKey : completeKeys) {
                try {
                    Completion completion = redisJsonService.get(completeKey, Completion.class);
                    if (completion != null && completion.getCompletionId() != null) {
                        completedClaimIds.add(completion.getCompletionId());
                    }
                } catch (Exception e) {
                    System.err.println("Warning: Failed to read completion record '" + completeKey + "': " + e.getMessage());
                }
            }
        }

        // Collect all claim records that haven't been completed
        List<ClaimDiffEntry> diffEntries = new ArrayList<>();
        for (String claimKey : claimKeys) {
            try {
                ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);
                if (claimRecord != null) {
                    String claimId = claimRecord.getClaimId();

                    // Check if this claim has been completed
                    if (!completedClaimIds.contains(claimId)) {
                        String alias = AliasUtils.generateAlias(claimId);
                        String verifyUrl = claimRecord.getVerifyUrl();

                        diffEntries.add(new ClaimDiffEntry(alias, claimId, verifyUrl));
                    }
                }
            } catch (Exception e) {
                System.err.println("Warning: Failed to read claim record '" + claimKey + "': " + e.getMessage());
            }
        }

        // Sort by alias
        diffEntries.sort((a, b) -> a.alias().compareTo(b.alias()));

        // Generate report
        System.out.println("\n--- Claim/Complete Diff Report for Event: " + eventName + " ---");
        System.out.println("Total Claims: " + claimKeys.size());
        System.out.println("Total Completions: " + completedClaimIds.size());
        System.out.println("Claims without Completions: " + diffEntries.size());
        System.out.println();
        System.out.println("Alias,ClaimId,VerifyUrl");

        // Output diff entries
        for (ClaimDiffEntry entry : diffEntries) {
            System.out.println(entry.alias() + "," + entry.claimId() + "," + entry.verifyUrl());
        }
    }

    /**
     * Record to hold claim diff entry for sorting and display
     */
    private record ClaimDiffEntry(String alias, String claimId, String verifyUrl) {}

    /**
     * Record to hold claim details for sorting and display
     */
    private record ClaimDetails(String claimId, String alias, String proofUrl, String timestamp, String tokenExpiration) {}

    /**
     * Parses a datetime string in the specified timezone and converts to UTC Instant.
     * Accepts: yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm
     * The input datetime is interpreted as being in the specified timezone,
     * and is converted to UTC for storage.
     *
     * @param datetime the datetime string to parse
     * @param timezone the timezone the datetime is in (e.g., "America/New_York")
     * @return Instant in UTC, or null if datetime is null/empty
     */
    private String readTimezone() throws IOException {
        while (true) {
            System.out.print("Enter timezone (e.g., America/New_York): ");
            String input = reader.readLine();
            if (input == null) {
                throw new IOException("End of input while reading timezone");
            }
            String trimmed = input.trim();
            if (trimmed.isEmpty()) {
                System.out.println("Timezone is required. Use an IANA zone like America/New_York or UTC.");
                continue;
            }
            try {
                java.time.ZoneId.of(trimmed);
                return trimmed;
            } catch (Exception e) {
                System.out.println("Invalid timezone '" + trimmed + "'. Try America/New_York, UTC, Europe/London, etc.");
            }
        }
    }

    private Instant parseDateTime(String datetime, String timezone) {
        if (datetime == null || datetime.isEmpty()) {
            return null;
        }

        String normalized = datetime.trim();

        // If it's already a full ISO-8601 format with timezone, parse it directly
        if (normalized.endsWith("Z") || normalized.contains("+") || normalized.matches(".*[+-]\\d{2}:\\d{2}$")) {
            return Instant.parse(normalized);
        }

        // Parse the datetime in the specified timezone and convert to UTC
        try {
            java.time.ZoneId zoneId = java.time.ZoneId.of(timezone);
            java.time.LocalDateTime localDateTime;

            // Format: yyyy-mm-ddThh:mm:ss
            if (normalized.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}")) {
                localDateTime = java.time.LocalDateTime.parse(normalized);
            }
            // Format: yyyy-mm-ddThh:mm (add :00 for seconds)
            else if (normalized.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}")) {
                localDateTime = java.time.LocalDateTime.parse(normalized + ":00");
            }
            // If format doesn't match, try parsing with time
            else {
                localDateTime = java.time.LocalDateTime.parse(normalized);
            }

            // Convert from the specified timezone to UTC
            return localDateTime.atZone(zoneId).toInstant();

        } catch (Exception e) {
            System.err.println("Error parsing datetime '" + datetime + "' in timezone '" + timezone + "': " + e.getMessage());
            return null;
        }
    }

    /**
     * Updates the expiration date of claim tokens for all claims or a specific claim in a particular event.
     * Regenerates JWT tokens with the new expiration date while preserving the claim ID.
     * @throws IOException if there's an error reading input
     */
    private void updateClaimTokenExpiration() throws IOException {
        System.out.println("\n--- Update Claim Token Expiration ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();

        // Validate event exists
        EventDetails eventDetails;
        try {
            eventDetails = eventStore.find(eventName).orElse(null);
            if (eventDetails == null) {
                System.out.println("Event '" + eventName + "' not found.");
                return;
            }
        } catch (Exception e) {
            System.err.println("Failed to load event: " + e.getMessage());
            return;
        }

        // Ask if updating all claims or just one
        System.out.print("\nUpdate all claim tokens or just one? (all/one): ");
        String updateScope = reader.readLine();

        if (updateScope == null || updateScope.trim().isEmpty()) {
            System.out.println("Invalid choice. Operation cancelled.");
            return;
        }

        updateScope = updateScope.trim().toLowerCase();

        if ("one".equals(updateScope)) {
            updateSingleClaimToken(eventName, eventDetails);
        } else if ("all".equals(updateScope)) {
            updateAllClaimTokens(eventName, eventDetails);
        } else {
            System.out.println("Invalid choice. Please enter 'all' or 'one'. Operation cancelled.");
        }
    }

    /**
     * Updates the expiration date of a single claim token.
     * @param eventName the event name
     * @param eventDetails the event details
     * @throws IOException if there's an error reading input
     */
    private void updateSingleClaimToken(String eventName, EventDetails eventDetails) throws IOException {
        System.out.print("Enter claim ID: ");
        String claimId = reader.readLine();

        if (claimId == null || claimId.trim().isEmpty()) {
            System.out.println("Claim ID cannot be empty. Operation cancelled.");
            return;
        }

        claimId = claimId.trim();

        // Construct the claim key
        String claimKey = "claim:" + eventName + ":" + claimId;

        // Check if the claim exists
        if (!redisTemplate.hasKey(claimKey)) {
            System.out.println("Claim with ID '" + claimId + "' not found for event '" + eventName + "'.");
            return;
        }

        // Get the current timezone from the event
        String timezone = eventDetails.getTimezone();
        System.out.println("\nEvent timezone: " + timezone);
        System.out.println("Date should be entered in " + timezone + " timezone.");
        System.out.print("Enter new expiration date and time (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        String expirationInput = reader.readLine();

        if (expirationInput == null || expirationInput.trim().isEmpty()) {
            System.out.println("Expiration date cannot be empty. Operation cancelled.");
            return;
        }

        // Parse the expiration date
        Instant expirationInstant = parseDateTime(expirationInput, timezone);
        if (expirationInstant == null) {
            System.out.println("Failed to parse expiration date. Operation cancelled.");
            return;
        }

        Date expirationDate = Date.from(expirationInstant);

        // Confirm the operation
        System.out.println("\nYou are about to update the claim token for claim ID: " + claimId);
        System.out.println("New expiration date (UTC): " + expirationInstant.toString());
        System.out.println("New expiration date (" + timezone + "): " + formatDateForDisplay(expirationInstant, timezone));
        System.out.print("Proceed with update? (yes/no): ");
        String confirm = reader.readLine();

        if (!"yes".equalsIgnoreCase(confirm)) {
            System.out.println("Operation cancelled.");
            return;
        }

        // Update the claim record
        try {
            ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);
            if (claimRecord != null) {
                // Generate a new token with the same claim ID but new expiration
                String newToken = generateClaimToken(claimId, expirationDate);

                // Update the claim record with the new token
                claimRecord.setClaimToken(newToken);

                // Save the updated record back to Redis
                redisJsonService.set(claimKey, claimRecord);

                System.out.println("\n--- Update Complete ---");
                System.out.println("Successfully updated claim token for claim ID: " + claimId);
            } else {
                System.err.println("Failed to read claim record. Operation cancelled.");
            }
        } catch (Exception e) {
            System.err.println("Error updating claim record: " + e.getMessage());
        }
    }

    /**
     * Updates the expiration date of all claim tokens for an event.
     * @param eventName the event name
     * @param eventDetails the event details
     * @throws IOException if there's an error reading input
     */
    private void updateAllClaimTokens(String eventName, EventDetails eventDetails) throws IOException {
        // Get all claim keys for this event
        String claimKeyPattern = "claim:" + eventName + ":*";
        Set<String> claimKeys = redisTemplate.keys(claimKeyPattern);

        if (claimKeys == null || claimKeys.isEmpty()) {
            System.out.println("No claims found for event '" + eventName + "'.");
            return;
        }

        System.out.println("Found " + claimKeys.size() + " claim(s) for event '" + eventName + "'.");

        // Get the current timezone from the event
        String timezone = eventDetails.getTimezone();
        System.out.println("\nEvent timezone: " + timezone);
        System.out.println("Date should be entered in " + timezone + " timezone.");
        System.out.print("Enter new expiration date and time (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        String expirationInput = reader.readLine();

        if (expirationInput == null || expirationInput.trim().isEmpty()) {
            System.out.println("Expiration date cannot be empty. Operation cancelled.");
            return;
        }

        // Parse the expiration date
        Instant expirationInstant = parseDateTime(expirationInput, timezone);
        if (expirationInstant == null) {
            System.out.println("Failed to parse expiration date. Operation cancelled.");
            return;
        }

        Date expirationDate = Date.from(expirationInstant);

        // Confirm the operation
        System.out.println("\nYou are about to update " + claimKeys.size() + " claim token(s).");
        System.out.println("New expiration date (UTC): " + expirationInstant.toString());
        System.out.println("New expiration date (" + timezone + "): " + formatDateForDisplay(expirationInstant, timezone));
        System.out.print("Proceed with update? (yes/no): ");
        String confirm = reader.readLine();

        if (!"yes".equalsIgnoreCase(confirm)) {
            System.out.println("Operation cancelled.");
            return;
        }

        // Process each claim record
        int successCount = 0;
        int failureCount = 0;

        for (String claimKey : claimKeys) {
            try {
                ClaimRecord claimRecord = redisJsonService.get(claimKey, ClaimRecord.class);
                if (claimRecord != null) {
                    // Get the claim ID from the existing token
                    String claimId = claimRecord.getClaimId();

                    if (claimId == null || claimId.isEmpty()) {
                        System.err.println("Warning: Claim record at key '" + claimKey + "' has no claim ID. Skipping.");
                        failureCount++;
                        continue;
                    }

                    // Generate a new token with the same claim ID but new expiration
                    String newToken = generateClaimToken(claimId, expirationDate);

                    // Update the claim record with the new token
                    claimRecord.setClaimToken(newToken);

                    // Save the updated record back to Redis
                    redisJsonService.set(claimKey, claimRecord);

                    successCount++;
                } else {
                    System.err.println("Warning: Failed to read claim record at key '" + claimKey + "'. Skipping.");
                    failureCount++;
                }
            } catch (Exception e) {
                System.err.println("Error updating claim record at key '" + claimKey + "': " + e.getMessage());
                failureCount++;
            }
        }

        // Report results
        System.out.println("\n--- Update Complete ---");
        System.out.println("Successfully updated: " + successCount + " claim(s)");
        if (failureCount > 0) {
            System.out.println("Failed to update: " + failureCount + " claim(s)");
        }
    }

    /**
     * Generates a new claim token with the specified claim ID and expiration date.
     * This is a helper method that mimics the TokenService.generateClaimToken functionality.
     *
     * @param claimId the claim ID to embed in the token
     * @param expirationDate the expiration date for the token
     * @return the generated JWT token
     */
    private String generateClaimToken(String claimId, Date expirationDate) {
        if (expirationDate == null) {
            throw new IllegalArgumentException("Expiration date cannot be null");
        }

        Date now = new Date();

        // Get the shared secret from config properties
        String sharedSecret = configProperties.getApplication().getTokens().getSharedSecret();
        if (sharedSecret == null || sharedSecret.isEmpty()) {
            throw new IllegalStateException("Shared secret not configured in application properties.");
        }

        SecretKey secretKey = Keys.hmacShaKeyFor(sharedSecret.getBytes(StandardCharsets.UTF_8));

        return Jwts.builder()
                .claim("claimId", claimId)
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(secretKey)
                .compact();
    }

    /**
     * Extracts the expiration date from a JWT claim token and formats it for display.
     *
     * @param claimToken the JWT token to extract expiration from
     * @param timezone the timezone to use for formatting
     * @return formatted expiration date string or "N/A" if token is invalid
     */
    private String extractTokenExpiration(String claimToken, String timezone) {
        if (claimToken == null || claimToken.isEmpty()) {
            return "N/A";
        }

        try {
            // Get the shared secret from config properties
            String sharedSecret = configProperties.getApplication().getTokens().getSharedSecret();
            if (sharedSecret == null || sharedSecret.isEmpty()) {
                return "N/A";
            }

            SecretKey secretKey = Keys.hmacShaKeyFor(sharedSecret.getBytes(StandardCharsets.UTF_8));

            // Parse the token and extract expiration
            Date expiration = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(claimToken)
                    .getPayload()
                    .getExpiration();

            if (expiration == null) {
                return "N/A";
            }

            // Convert Date to Instant and format
            Instant expirationInstant = expiration.toInstant();
            return formatDateForDisplay(expirationInstant, timezone);

        } catch (Exception e) {
            // If token parsing fails, return N/A
            return "N/A";
        }
    }

    private void cleanup() {
        System.out.println("\nExiting...");
        try {
            if (reader != null) {
                reader.close();
            }
        } catch (IOException e) {
            // Ignore
        }
        // Shut down Spring context
        SpringApplication.exit(context, () -> 0);
    }
}