package dev.dogeared.util;

import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.EventDetails;
import dev.dogeared.service.AliasUtils;
import dev.dogeared.service.DateFormatter;
import dev.dogeared.service.RedisJsonService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.redis.core.RedisTemplate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standalone Spring Boot command-line utility for managing EventDetails records in Redis.
 *
 * Usage:
 *   mvn spring-boot:run -Dspring-boot.run.arguments="--spring.data.redis.host=localhost"
 *
 * Or build and run:
 *   mvn package
 *   java -jar target/owasp-top10-llm-1.0.0.jar --spring.profiles.active=util
 *
 * Spring Boot properties can be passed via command line:
 *   --spring.data.redis.host=localhost
 *   --spring.data.redis.port=6379
 *   --spring.data.redis.username=user
 *   --spring.data.redis.password=pass
 */
@SpringBootApplication
@ComponentScan(basePackages = {"dev.dogeared.config", "dev.dogeared.service", "dev.dogeared.util"})
public class EventUtil implements CommandLineRunner {

    private static final String EVENT_KEY_PREFIX = "event:";

    private final RedisJsonService redisJsonService;
    private final RedisTemplate<String, String> redisTemplate;
    private final ConfigurableApplicationContext context;
    private BufferedReader reader;

    public EventUtil(RedisJsonService redisJsonService,
                     RedisTemplate<String, String> redisTemplate,
                     ConfigurableApplicationContext context) {
        this.redisJsonService = redisJsonService;
        this.redisTemplate = redisTemplate;
        this.context = context;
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
        System.out.println("8. Exit");
        System.out.print("Enter your choice: ");
    }

    private void createEvent() throws IOException {
        System.out.println("\n--- Create Event ---");

        System.out.print("Enter event name (key): ");
        String eventName = reader.readLine();
        String key = EVENT_KEY_PREFIX + eventName;

        // Check if event already exists
        if (redisTemplate.hasKey(key)) {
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
        System.out.print("Enter timezone (e.g., America/New_York): ");
        String timezone = reader.readLine();
        eventDetails.setTimezone(timezone);

        System.out.println("\nAll dates should be entered in " + timezone + " timezone.");
        System.out.println("They will be automatically converted to UTC for storage.\n");

        System.out.print("Enter start date (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        eventDetails.setStartDate(parseDateTime(reader.readLine(), timezone));

        System.out.print("Enter end date (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        eventDetails.setEndDate(parseDateTime(reader.readLine(), timezone));

        System.out.print("Enter prize claim start date (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm, optional): ");
        String prizeClaimStart = reader.readLine();
        if (!prizeClaimStart.isEmpty()) {
            eventDetails.setPrizeClaimStartDate(parseDateTime(prizeClaimStart, timezone));
        }

        System.out.print("Enter prize claim end date (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm, optional): ");
        String prizeClaimEnd = reader.readLine();
        if (!prizeClaimEnd.isEmpty()) {
            eventDetails.setPrizeClaimEndDate(parseDateTime(prizeClaimEnd, timezone));
        }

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

        // Add currencies
        Map<String, EventDetails.CurrencyDetails> currencies = addCurrencies();
        if (!currencies.isEmpty()) {
            eventDetails.setCurrencies(currencies);
        }

        // Save to Redis using RedisJsonService
        try {
            redisJsonService.set(key, eventDetails);
            System.out.println("Event created successfully!");
        } catch (Exception e) {
            System.err.println("Failed to create event: " + e.getMessage());
        }
    }

    private void readEvent() throws IOException {
        System.out.println("\n--- Read Event ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();
        String key = EVENT_KEY_PREFIX + eventName;

        try {
            EventDetails eventDetails = redisJsonService.get(key, EventDetails.class);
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
        String key = EVENT_KEY_PREFIX + eventName;

        EventDetails eventDetails;
        try {
            eventDetails = redisJsonService.get(key, EventDetails.class);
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
        System.out.print("Timezone [" + currentTimezone + "]: ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setTimezone(input);
            currentTimezone = input; // Update for date display formatting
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

        System.out.print("Prize claim start date [" + formatDateForDisplay(eventDetails.getPrizeClaimStartDate(), currentTimezone) + "] (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setPrizeClaimStartDate(parseDateTime(input, currentTimezone));
        }

        System.out.print("Prize claim end date [" + formatDateForDisplay(eventDetails.getPrizeClaimEndDate(), currentTimezone) + "] (yyyy-mm-ddThh:mm:ss or yyyy-mm-ddThh:mm): ");
        input = reader.readLine();
        if (!input.isEmpty()) {
            eventDetails.setPrizeClaimEndDate(parseDateTime(input, currentTimezone));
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

        // Manage currencies
        System.out.print("\nManage currencies? (yes/no): ");
        if ("yes".equalsIgnoreCase(reader.readLine())) {
            Map<String, EventDetails.CurrencyDetails> currencies = manageCurrencies(eventDetails.getCurrencies());
            eventDetails.setCurrencies(currencies);
        }

        // Save to Redis using RedisJsonService
        try {
            redisJsonService.set(key, eventDetails);
            System.out.println("Event updated successfully!");
        } catch (Exception e) {
            System.err.println("Failed to update event: " + e.getMessage());
        }
    }

    private void deleteEvent() throws IOException {
        System.out.println("\n--- Delete Event ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();
        String key = EVENT_KEY_PREFIX + eventName;

        if (!redisTemplate.hasKey(key)) {
            System.out.println("Event not found.");
            return;
        }

        System.out.print("Are you sure you want to delete this event? (yes/no): ");
        String confirm = reader.readLine();
        if ("yes".equalsIgnoreCase(confirm)) {
            redisTemplate.delete(key);
            System.out.println("Event deleted successfully!");
        } else {
            System.out.println("Delete cancelled.");
        }
    }

    private void listEvents() {
        System.out.println("\n--- List All Events ---");

        Set<String> keys = redisTemplate.keys(EVENT_KEY_PREFIX + "*");

        if (keys == null || keys.isEmpty()) {
            System.out.println("No events found.");
            return;
        }

        System.out.println("Found " + keys.size() + " event(s):");
        for (String key : keys) {
            String eventName = key.substring(EVENT_KEY_PREFIX.length());
            System.out.println("  - " + eventName);
        }
    }

    private void generateClaimsReport() throws IOException {
        System.out.println("\n--- Generate Claims Report ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();
        String eventKey = EVENT_KEY_PREFIX + eventName;

        // Validate event exists
        EventDetails eventDetails;
        try {
            eventDetails = redisJsonService.get(eventKey, EventDetails.class);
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

    private void displayEventDetails(EventDetails eventDetails) {
        System.out.println("\n--- Event Details ---");
        System.out.println("Max Prizes: " + eventDetails.getMaxPrizes());
        System.out.println("Claimed Prizes: " + eventDetails.getClaimedPrizes());
        System.out.println("Timezone: " + eventDetails.getTimezone());

        // Format dates using the configured timezone
        String timezone = eventDetails.getTimezone();
        System.out.println("Start Date: " + formatDateForDisplay(eventDetails.getStartDate(), timezone));
        System.out.println("End Date: " + formatDateForDisplay(eventDetails.getEndDate(), timezone));
        System.out.println("Prize Claim Start Date: " + formatDateForDisplay(eventDetails.getPrizeClaimStartDate(), timezone));
        System.out.println("Prize Claim End Date: " + formatDateForDisplay(eventDetails.getPrizeClaimEndDate(), timezone));

        System.out.println("Terms and Conditions Link: " + eventDetails.getTermsAndConditionsUrl());
        System.out.println("Support Link: " + eventDetails.getSupportUrl());
        System.out.println("Show QR Code on Leaderboard: " + (eventDetails.getLeaderboardQrCode() != null ? eventDetails.getLeaderboardQrCode() : "true"));
        System.out.println("Leaderboard Refresh Interval: " + (eventDetails.getLeaderboardRefresh() != null ? eventDetails.getLeaderboardRefresh() + " seconds" : "20 seconds"));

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

    private Map<String, EventDetails.CurrencyDetails> addCurrencies() throws IOException {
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

            currencies.put(currencyKey, currencyDetails);
            System.out.println("Currency '" + currencyKey + "' added.");
        }

        return currencies;
    }

    private Map<String, EventDetails.CurrencyDetails> manageCurrencies(
            Map<String, EventDetails.CurrencyDetails> existingCurrencies) throws IOException {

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
                    addCurrency(currencies);
                    break;
                case "2":
                    removeCurrency(currencies);
                    break;
                case "3":
                    updateCurrency(currencies);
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

    private void addCurrency(Map<String, EventDetails.CurrencyDetails> currencies) throws IOException {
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

    private void updateCurrency(Map<String, EventDetails.CurrencyDetails> currencies) throws IOException {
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

        System.out.println("Currency '" + currencyKey + "' updated.");
    }

    private void listClaimsDetails() throws IOException {
        System.out.println("\n--- List Claims Details ---");
        System.out.print("Enter event name: ");
        String eventName = reader.readLine();
        String eventKey = EVENT_KEY_PREFIX + eventName;

        // Validate event exists
        EventDetails eventDetails;
        try {
            eventDetails = redisJsonService.get(eventKey, EventDetails.class);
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
                    String timestamp = claimRecord.getTimestamp();

                    claimDetailsList.add(new ClaimDetails(claimId, alias, proofUrl, timestamp));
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
        System.out.println("ClaimId,Alias,Timestamp,ProofUrl");

        // Output sorted claim details
        for (ClaimDetails details : claimDetailsList) {
            System.out.println(details.claimId() + "," + details.alias() + "," +
                             details.timestamp() + "," + details.proofUrl());
        }
    }

    /**
     * Record to hold claim details for sorting and display
     */
    private record ClaimDetails(String claimId, String alias, String proofUrl, String timestamp) {}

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