package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.Completion;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers TokenService methods left untested by the real-Redis suites
 * (TokenServiceLeaderboardSortTest, PickupTokenTest) and the completion-token
 * suite (TokenServiceCompletionTest): claim tokens, prize completion storage,
 * hasUserAlreadyWonPrize, removeCompletionToken, generateToken, and the
 * getClaimsByPattern edge branches (empty scan, per-key deserialization
 * failure/null skip) that require full control over the Redis mock.
 */
@ExtendWith(MockitoExtension.class)
class TokenServiceGapTest {

    private static final String SHARED_SECRET =
        "test-shared-secret-that-is-long-enough-for-hs256-algorithm";

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Application application;

    @Mock
    private ConfigProperties.Tokens tokens;

    @Mock
    private ConfigProperties.Tokens.Challenge challenge;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private RedisJsonService redisJsonService;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        lenient().when(configProperties.getApplication()).thenReturn(application);
        lenient().when(application.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getSharedSecret()).thenReturn(SHARED_SECRET);
        tokenService = new TokenService(configProperties, redisTemplate, redisJsonService);
    }

    // --- generateToken ---

    @Test
    void generateToken_producesAValidTokenUsingConfiguredExpiration() {
        when(tokens.getChallenge()).thenReturn(challenge);
        when(challenge.getExpiration()).thenReturn(60_000L);

        String token = tokenService.generateToken();

        assertNotNull(token);
        assertTrue(token.contains("."));
        assertTrue(tokenService.isTokenValid(token));
    }

    // --- generateClaimToken / generateUniqueClaimId ---

    @Test
    void generateClaimToken_throwsWhenExpirationDateIsNull() {
        assertThrows(IllegalArgumentException.class,
            () -> tokenService.generateClaimToken("claim-id", null));
    }

    @Test
    void generateClaimToken_producesAValidTokenCarryingTheClaimId() {
        Date expiration = Date.from(Instant.now().plus(7, ChronoUnit.DAYS));

        String token = tokenService.generateClaimToken("claim-abc-123", expiration);

        assertNotNull(token);
        assertTrue(tokenService.isTokenValid(token));

        SecretKey verifyKey = Keys.hmacShaKeyFor(SHARED_SECRET.getBytes(StandardCharsets.UTF_8));
        Claims claims = Jwts.parser()
            .verifyWith(verifyKey)
            .build()
            .parseSignedClaims(token)
            .getPayload();
        assertEquals("claim-abc-123", claims.get("claimId", String.class));
    }

    @Test
    void generateUniqueClaimId_generatesUniqueValidUuids() {
        String id1 = tokenService.generateUniqueClaimId();
        String id2 = tokenService.generateUniqueClaimId();

        assertNotNull(id1);
        assertNotEquals(id1, id2);
        assertTrue(id1.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    // --- hasUserAlreadyWonPrize ---

    @Test
    void hasUserAlreadyWonPrize_delegatesToRedisTemplateHasKey_true() {
        when(redisTemplate.hasKey("complete:evt:github:alice")).thenReturn(true);

        assertTrue(tokenService.hasUserAlreadyWonPrize("complete:evt:github:alice"));
    }

    @Test
    void hasUserAlreadyWonPrize_delegatesToRedisTemplateHasKey_false() {
        when(redisTemplate.hasKey("complete:evt:github:bob")).thenReturn(false);

        assertFalse(tokenService.hasUserAlreadyWonPrize("complete:evt:github:bob"));
    }

    // --- storePrizeCompletion ---

    @Test
    void storePrizeCompletion_buildsCompletionFromEGifterResponseAndStoresIt() {
        EGifterOrdersResponse egifterResponse = buildEGifterResponse();

        tokenService.storePrizeCompletion(
            "complete:evt:github:alice", "https://github.com/alice/repo",
            "completion-id-1", egifterResponse
        );

        ArgumentCaptor<Completion> captor = ArgumentCaptor.forClass(Completion.class);
        verify(redisJsonService).set(eq("complete:evt:github:alice"), captor.capture());

        Completion stored = captor.getValue();
        assertEquals("https://github.com/alice/repo", stored.getVerifyUrl());
        assertEquals("completion-id-1", stored.getCompletionId());
        assertNotNull(stored.getPrizeInfo());
        assertEquals("order-1", stored.getPrizeInfo().getOrderId());
        assertEquals("PO-1", stored.getPrizeInfo().getPoNumber());
        assertEquals("claim-1", stored.getPrizeInfo().getClaimId());
        assertEquals("https://egifter.com/claim/xyz", stored.getPrizeInfo().getClaimLink());
        assertEquals("answer-1", stored.getPrizeInfo().getClaimLinkChallengeAnswer());
    }

    @Test
    void storePrizeCompletion_wrapsSerializationFailureAsRuntimeException() {
        EGifterOrdersResponse egifterResponse = buildEGifterResponse();
        doThrow(new RuntimeException("redis down"))
            .when(redisJsonService).set(anyString(), any(Completion.class));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> tokenService.storePrizeCompletion(
            "complete:evt:github:alice", "https://github.com/alice/repo",
            "completion-id-1", egifterResponse
        ));

        assertEquals("Failed to store prize completion record", ex.getMessage());
        assertNotNull(ex.getCause());
    }

    private EGifterOrdersResponse buildEGifterResponse() {
        EGifterOrdersResponse response = new EGifterOrdersResponse();
        response.setId("order-1");
        response.setPoNumber("PO-1");

        EGifterOrdersResponse.ClaimData claimData = new EGifterOrdersResponse.ClaimData();
        claimData.setId("claim-1");
        claimData.setClaimLink("https://egifter.com/claim/xyz");
        claimData.setClaimLinkChallengeAnswer("answer-1");

        EGifterOrdersResponse.LineItem lineItem = new EGifterOrdersResponse.LineItem();
        lineItem.setClaimData(List.of(claimData));

        response.setLineItems(List.of(lineItem));
        return response;
    }

    // --- removeCompletionToken ---

    @Test
    void removeCompletionToken_deletesTheOrderedKey() {
        tokenService.removeCompletionToken("completion-xyz");

        verify(redisTemplate).delete("ordered:completion-xyz");
    }

    // --- getClaimsByPattern edge branches ---

    @Test
    void getClaimsByPattern_returnsEmptyList_whenScanFindsNoKeys() {
        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(false);
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);

        List<ClaimRecord> result = tokenService.getClaimsByPattern("claim:evt:*", 10);

        assertTrue(result.isEmpty());
        verify(cursor).close();
    }

    @Test
    void getClaimsByPattern_skipsKeysThatFailToDeserialize_andKeysThatReturnNull() {
        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(true, true, true, false);
        when(cursor.next()).thenReturn("claim:evt:bad", "claim:evt:missing", "claim:evt:good");
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);

        when(redisJsonService.get(eq("claim:evt:bad"), eq(ClaimRecord.class)))
            .thenThrow(new RuntimeException("malformed json"));
        when(redisJsonService.get(eq("claim:evt:missing"), eq(ClaimRecord.class))).thenReturn(null);

        ClaimRecord good = new ClaimRecord(
            "good-id", Instant.now().toString(), "tok", "USD", "https://github.com/x/y"
        );
        when(redisJsonService.get(eq("claim:evt:good"), eq(ClaimRecord.class))).thenReturn(good);

        List<ClaimRecord> result = tokenService.getClaimsByPattern("claim:evt:*", 10);

        assertEquals(1, result.size());
        assertEquals("good-id", result.getFirst().getClaimId());
    }
}
