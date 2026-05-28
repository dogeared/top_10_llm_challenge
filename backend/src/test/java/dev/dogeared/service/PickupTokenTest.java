package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.PickupClaimRef;
import dev.dogeared.model.PickupRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PickupTokenTest {

    @Mock private ConfigProperties configProperties;
    @Mock private ConfigProperties.Application application;
    @Mock private ConfigProperties.Tokens tokens;
    @Mock private RedisTemplate<String, String> redisTemplate;
    @Mock private RedisJsonService redisJsonService;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        lenient().when(configProperties.getApplication()).thenReturn(application);
        lenient().when(application.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getSharedSecret()).thenReturn(
            "test-shared-secret-that-is-long-enough-for-hs256-algorithm"
        );
        tokenService = new TokenService(configProperties, redisTemplate, redisJsonService);
    }

    @Test
    void pickupTokensAreUrlSafeAndUnique() {
        String t1 = tokenService.generatePickupToken();
        String t2 = tokenService.generatePickupToken();
        assertNotNull(t1);
        assertEquals(32, t1.length(), "pickup token should be 32 hex chars (UUID without dashes)");
        assertTrue(t1.matches("[0-9a-f]+"), "pickup token should be URL-safe (hex)");
        assertNotEquals(t1, t2, "pickup tokens should be unique");
    }

    @Test
    void storePickupRecordPersistsUnderEventScopedKeyWith30MinuteTtl() {
        PickupRecord record = new PickupRecord("comp-id", "comp-jwt", "USD");

        tokenService.storePickupRecord("event-a", "tok-1", record);

        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<PickupRecord> valueCap = ArgumentCaptor.forClass(PickupRecord.class);
        ArgumentCaptor<Long> ttlCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<TimeUnit> unitCap = ArgumentCaptor.forClass(TimeUnit.class);
        verify(redisJsonService).set(keyCap.capture(), valueCap.capture(), ttlCap.capture(), unitCap.capture());

        assertEquals("pickup:event-a:tok-1", keyCap.getValue());
        assertEquals(record, valueCap.getValue());
        // 30 minutes = 1_800_000 ms. The TTL is intentionally generous so the
        // player has time to scan → make a repo → upload JSON → hit verify.
        assertEquals(30L * 60L * 1000L, ttlCap.getValue());
        assertEquals(TimeUnit.MILLISECONDS, unitCap.getValue());
    }

    @Test
    void getPickupRecordReadsFromEventScopedKey() {
        PickupRecord record = new PickupRecord("c", "t", null);
        when(redisJsonService.get("pickup:event-b:tok-9", PickupRecord.class)).thenReturn(record);

        assertEquals(record, tokenService.getPickupRecord("event-b", "tok-9"));
    }

    @Test
    void removePickupRecordDeletesEventScopedKey() {
        tokenService.removePickupRecord("event-c", "tok-x");
        verify(redisTemplate).delete("pickup:event-c:tok-x");
    }

    @Test
    void storePickupClaimRefWritesReverseIndexWithSameTtl() {
        PickupClaimRef ref = new PickupClaimRef("claim-1", "claim-jwt", null);

        tokenService.storePickupClaimRef("event-a", "completion-x", ref);

        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<PickupClaimRef> valueCap = ArgumentCaptor.forClass(PickupClaimRef.class);
        ArgumentCaptor<Long> ttlCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<TimeUnit> unitCap = ArgumentCaptor.forClass(TimeUnit.class);
        verify(redisJsonService).set(keyCap.capture(), valueCap.capture(), ttlCap.capture(), unitCap.capture());

        // Key format: pickup_claim:<event>:<completionId>. Matches the
        // KeyStorePrefix.PICKUP_CLAIM lowercase form so /api/pickup can join
        // the claim ref using just the event subdomain + completionId.
        assertEquals("pickup_claim:event-a:completion-x", keyCap.getValue());
        assertEquals(ref, valueCap.getValue());
        assertEquals(30L * 60L * 1000L, ttlCap.getValue());
        assertEquals(TimeUnit.MILLISECONDS, unitCap.getValue());
    }

    @Test
    void getPickupClaimRefReadsFromReverseIndexKey() {
        PickupClaimRef ref = new PickupClaimRef("c", "t", null);
        when(redisJsonService.get("pickup_claim:event-b:completion-y", PickupClaimRef.class))
            .thenReturn(ref);

        assertEquals(ref, tokenService.getPickupClaimRef("event-b", "completion-y"));
    }

    @Test
    void storePickupClaimRefCarriesClaimResponseWhenSet() {
        // After /api/claim succeeds, Top10Controller re-writes the reverse
        // index with the rendered response text so the pickup page can
        // re-show the gift-card link on a return visit. This guards the
        // claimResponse field — Jackson must round-trip it without dropping.
        PickupClaimRef ref = new PickupClaimRef("claim-1", "claim-jwt", "Your gift card link: ...");

        tokenService.storePickupClaimRef("event-a", "completion-x", ref);

        ArgumentCaptor<PickupClaimRef> valueCap = ArgumentCaptor.forClass(PickupClaimRef.class);
        verify(redisJsonService).set(
            org.mockito.ArgumentMatchers.eq("pickup_claim:event-a:completion-x"),
            valueCap.capture(),
            org.mockito.ArgumentMatchers.anyLong(),
            org.mockito.ArgumentMatchers.any(TimeUnit.class)
        );
        assertEquals("Your gift card link: ...", valueCap.getValue().claimResponse());
    }
}
