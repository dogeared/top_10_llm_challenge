package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.Completion;
import dev.dogeared.model.CompletionMeta;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.Cursor;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

@Service
public class TokenService {

    private final SecretKey secretKey;
    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;
    private final RedisJsonService redisJsonService;

    private final Logger log = LoggerFactory.getLogger(TokenService.class);

    public TokenService(
        ConfigProperties configProperties,
        RedisTemplate<String, String> redisTemplate,
        RedisJsonService redisJsonService
    ) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
        this.redisJsonService = redisJsonService;
        // must be > 256 bits
        this.secretKey = Keys.hmacShaKeyFor(
            configProperties.getApplication().getTokens().getSharedSecret().getBytes(StandardCharsets.UTF_8)
        );
    }

    public String generateToken() {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + configProperties.getApplication().getTokens().getChallenge().getExpiration());
        
        return Jwts.builder()
                .issuedAt(now)
                .expiration(expiration)
                .signWith(secretKey)
                .compact();
    }

    public String generateCompletionToken(String completionId, Date expirationDate) {
        if (expirationDate == null) {
            throw new IllegalArgumentException("Expiration date cannot be null");
        }

        Date now = new Date();

        return Jwts.builder()
                .claim("completionId", completionId)
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(secretKey)
                .compact();
    }

    public boolean isTokenValid(String token) {
        if (token == null) {
            return false;
        }

        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            return claims.getExpiration().after(new Date());
        } catch (Exception e) {
            // Without this, the caller — usually Top10Controller.validateCompletionToken —
            // raises a generic "Invalid or expired completion token" with no signal about
            // whether the cause was a bad signature, malformed JWT, expiration, or
            // something else. Logging the underlying exception class + message is the
            // minimum needed to triage.
            log.warn("isTokenValid rejected a token: {}: {}", e.getClass().getSimpleName(), e.getMessage());
            return false;
        }
    }

    public String getCompletionIdFromToken(String token) {
        if (token == null) {
            return null;
        }

        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            return claims.get("completionId", String.class);
        } catch (Exception e) {
            log.warn("getCompletionIdFromToken failed: {}: {}", e.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }

    // Methods moved from CompletionTokenService
    public String generateUniqueCompletionId() {
        return UUID.randomUUID().toString();
    }

    public void storeCompletionToken(String completionId, String jwt) {
        // Store with configurable expiration - completionId is key, jwt is value
        long expirationMs = configProperties.getApplication().getTokens().getCompletion().getExpiration();
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        redisTemplate.opsForValue().set(orderSuccessKey, jwt, expirationMs, TimeUnit.MILLISECONDS);
    }

    public String getCompletionToken(String completionId) {
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        return redisTemplate.opsForValue().get(orderSuccessKey);
    }

    // Leaderboard skill metrics for a completion (chatbot Gauntlet). Stored
    // under a side key with the same TTL as the completion token so it lives
    // exactly as long as the token is redeemable. Updated on each level clear.
    public void storeCompletionMeta(String completionId, int maxLevel, int messages) {
        long expirationMs = configProperties.getApplication().getTokens().getCompletion().getExpiration();
        String key = KeyStorePrefix.ORDERED_META + ":" + completionId;
        redisJsonService.set(key, new CompletionMeta(maxLevel, messages), expirationMs, TimeUnit.MILLISECONDS);
    }

    // Returns the completion's skill metrics, or null when none were recorded
    // (OWASP ordering completions, or completions minted before this existed).
    public CompletionMeta getCompletionMeta(String completionId) {
        String key = KeyStorePrefix.ORDERED_META + ":" + completionId;
        return redisJsonService.get(key, CompletionMeta.class);
    }

    /**
     * Records (or updates) a leaderboard row for a clear on a zero-prize event. Normally a row is
     * only written at /api/proof, but there is no proof or claim when nothing is at stake, and the
     * leaderboard is the whole point of those events (bragging rights). claimId == completionId so
     * the alias the player sees in the chatbot matches the leaderboard row. No TTL: the row is the
     * permanent record. The original timestamp is kept across higher-level clears, so the
     * earliest-clear tiebreak stays honest.
     */
    public void recordPrizelessClear(String eventName, String completionId, int maxLevel, int messages) {
        String key = KeyStorePrefix.CLAIM + ":" + eventName + ":" + completionId;
        ClaimRecord record = redisJsonService.get(key, ClaimRecord.class);
        if (record == null) {
            record = new ClaimRecord(completionId, Instant.now().toString(), null, null, null, completionId);
        }
        record.setMaxLevel(maxLevel);
        record.setMessages(messages);
        redisJsonService.set(key, record);
    }

    public boolean isValidCompletionId(String completionId) {
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        return redisTemplate.hasKey(orderSuccessKey);
    }

    public boolean hasUserAlreadyWonPrize(String key) {
        return redisTemplate.hasKey(key);
    }

    public void storePrizeCompletion(
        String key, String verifyUrl, String completionId,
        EGifterOrdersResponse egifterOrdersResponse
    ) {

        // Extract claim data from eGifter response
        EGifterOrdersResponse.ClaimData claimData =
            egifterOrdersResponse.getLineItems().getFirst().getClaimData().getFirst();

        // Create prize info object
        Completion.PrizeInfo prizeInfo = new Completion.PrizeInfo(
            egifterOrdersResponse.getId(),
            egifterOrdersResponse.getPoNumber(),
            claimData.getId(),
            claimData.getClaimLink(),
            claimData.getClaimLinkChallengeAnswer()
        );

        // Create completion object
        Completion completion = new Completion(verifyUrl, completionId, prizeInfo);

        try {
            // Store without expiration - prize completions are permanent records
            redisJsonService.set(key, completion);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store prize completion record", e);
        }
    }

    public List<ClaimRecord> getClaimsByPattern(String pattern, int limit) {
        List<ClaimRecord> claimRecords = new ArrayList<>();
        List<String> keys = new ArrayList<>();

        // Use ScanOptions to match the pattern and iterate over the cursor
        // Retrieve ALL keys first to ensure we can sort and get the earliest entries
        try (Cursor<String> cursor = redisTemplate.scan(ScanOptions.scanOptions().match(pattern).build())) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }

        log.debug("Found {} keys matching pattern {}", keys.size(), pattern);

        if (keys.isEmpty()) {
            return claimRecords;
        }

        // Retrieve and deserialize each completion
        for (String key : keys) {
            try {
                ClaimRecord claim = redisJsonService.get(key, ClaimRecord.class);
                if (claim != null) {
                    claimRecords.add(claim);
                }
            } catch (Exception e) {
                // Skip invalid entries but don't fail the entire operation
                log.error("Error parsing completion JSON from Redis for key: {}", key, e);
            }
        }

        log.debug("Deserialized {} completion records. Will sort and limit to {}", claimRecords.size(), limit);

        // Skill-based ranking: highest Gauntlet level first, then fewest
        // messages to solve, then earliest proof as the final tiebreak. Records
        // with no level (OWASP ordering / legacy) sort as level 0 and rank
        // below any levelled entry but are still shown; null message counts and
        // null/blank/malformed timestamps sort last within a tie (not first).
        return claimRecords.stream()
                .sorted(Comparator
                    .comparingInt((ClaimRecord c) -> c.getMaxLevel() == null ? 0 : c.getMaxLevel())
                    .reversed()
                    .thenComparingInt(c -> c.getMessages() == null ? Integer.MAX_VALUE : c.getMessages())
                    .thenComparing(c -> timestampSortKey(c.getTimestamp())))
                .limit(limit)
                .toList();
    }

    // Timestamp key for the leaderboard tiebreak: a valid ISO-8601 timestamp
    // sorts ascending (earliest proof wins), while null/blank/unparseable values
    // sort LAST so a bad timestamp can't jump ahead of legitimate rows.
    // DateFormatter.parseTimestamp maps these to Instant.MIN, which would sort
    // them FIRST — wrong for a tiebreak — so we map to Instant.MAX here instead.
    // Valid timestamps parse identically to DateFormatter.parseTimestamp.
    private static Instant timestampSortKey(String timestamp) {
        if (timestamp == null || timestamp.isBlank()) {
            return Instant.MAX;
        }
        try {
            return Instant.parse(timestamp);
        } catch (Exception e) {
            return Instant.MAX;
        }
    }

    public void removeCompletionToken(String completionId) {
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        redisTemplate.delete(orderSuccessKey);
    }

    // ---- Pickup token (public-machine handoff) -----------------------------
    //
    // When an event is configured with publicMachineMode=true the challenge
    // surfaces don't show the completion token to the public machine. Instead
    // we mint a short URL-safe pickup token, store the real completion JSON in
    // Redis under pickup:<event>:<token>, and hand back a URL the player loads
    // on their phone (via QR). 30 minutes is long enough for the player to
    // scan, create an SCM repo, upload the JSON, and hit Verify — and short
    // enough that an abandoned handoff doesn't linger.

    private static final long PICKUP_TTL_MS = 30L * 60L * 1000L;

    public String generatePickupToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public void storePickupRecord(String eventName, String pickupToken, PickupRecord record) {
        redisJsonService.set(pickupKey(eventName, pickupToken), record, PICKUP_TTL_MS, TimeUnit.MILLISECONDS);
    }

    public PickupRecord getPickupRecord(String eventName, String pickupToken) {
        return redisJsonService.get(pickupKey(eventName, pickupToken), PickupRecord.class);
    }

    public void removePickupRecord(String eventName, String pickupToken) {
        redisTemplate.delete(pickupKey(eventName, pickupToken));
    }

    private String pickupKey(String eventName, String pickupToken) {
        return KeyStorePrefix.PICKUP + ":" + eventName + ":" + pickupToken;
    }

    // Reverse index mapping completionId → {claimId, claimToken}. Written by
    // Top10Controller.proof after a successful submission so the pickup page
    // can resume mid-flow on revisit without persisting anything client-side.
    // TTL matches PICKUP_TTL_MS — once the pickup record dies the page can't
    // reach this anyway.

    public void storePickupClaimRef(String eventName, String completionId, PickupClaimRef ref) {
        redisJsonService.set(
            pickupClaimKey(eventName, completionId), ref, PICKUP_TTL_MS, TimeUnit.MILLISECONDS
        );
    }

    public PickupClaimRef getPickupClaimRef(String eventName, String completionId) {
        return redisJsonService.get(pickupClaimKey(eventName, completionId), PickupClaimRef.class);
    }

    /**
     * One claim by id, or null. The pickup page needs the claim's currency to resolve which
     * prize-claim window applies to it — the window is per currency, and the currency is only
     * settled once /api/proof has written the claim record.
     */
    public ClaimRecord getClaimRecord(String eventName, String claimId) {
        if (eventName == null || claimId == null || claimId.isBlank()) {
            return null;
        }
        return redisJsonService.get(
            KeyStorePrefix.CLAIM + ":" + eventName + ":" + claimId, ClaimRecord.class);
    }

    private String pickupClaimKey(String eventName, String completionId) {
        return KeyStorePrefix.PICKUP_CLAIM + ":" + eventName + ":" + completionId;
    }

    // Claim token methods
    public String generateClaimToken(String claimId, Date expirationDate) {
        if (expirationDate == null) {
            throw new IllegalArgumentException("Expiration date cannot be null");
        }

        Date now = new Date();

        return Jwts.builder()
                .claim("claimId", claimId)
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(secretKey)
                .compact();
    }

    public String generateUniqueClaimId() {
        return UUID.randomUUID().toString();
    }
}