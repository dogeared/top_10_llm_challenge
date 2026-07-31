package dev.dogeared.service;

import dev.dogeared.event.EventStore;
import dev.dogeared.model.EventDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Guards that {@code claimPrize}'s Redis mirror write serializes every {@code CurrencyDetails} field
 * through a REAL {@link RedisJsonService} + Jackson 3 — the write path the mocked EventServiceTest
 * bypasses. This is the gap that let the v2.2.0 silent-drop-of-eGifterProductId regression ship.
 *
 * <p>Events now live in Postgres; the Redis write here is the transition dual-write mirror. If a
 * future change causes a CurrencyDetails field to silently drop on serialization (a removed
 * {@code @JsonProperty}, a property-discovery change), this fails fast.
 */
@ExtendWith(MockitoExtension.class)
class EventServiceJacksonRoundTripTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> opsForValue;

    @Mock
    private EventStore eventStore;

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private EventService eventService;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(opsForValue);
        RedisJsonService realJsonService = new RedisJsonService(redisTemplate, mapper);
        eventService = new EventService(eventStore, realJsonService, true);
    }

    @Test
    void claimPrize_preserves_currencyDetails_through_jackson_roundtrip() {
        String eventName = "round-trip-event";
        String key = "event:" + eventName;

        // A healthy event, past start / future end so validation accepts it regardless of clock.
        String storedJson = """
            {
              "maxPrizes": 100,
              "claimedPrizes": 6,
              "startDate": "2020-01-01T00:00:00Z",
              "endDate": "2099-12-31T23:59:59Z",
              "timezone": "UTC",
              "currencies": {
                "USD": {"eGifterProductId": "PROD-USD-1", "prizeValue": 25, "regions": ["US"],
                        "claimStartDate": "2020-01-02T00:00:00Z", "claimEndDate": "2099-12-30T00:00:00Z"},
                "EUR": {"eGifterProductId": "PROD-EUR-1", "prizeValue": 22, "regions": ["DE", "FR"],
                        "claimStartDate": "2020-01-03T00:00:00Z", "claimEndDate": "2099-12-29T00:00:00Z"}
              }
            }
            """;
        EventDetails details = mapper.readValue(storedJson, EventDetails.class);

        // Postgres is the source of truth; the atomic increment succeeds and the re-read returns the
        // updated event, which claimPrize mirrors to Redis through the real Jackson serializer.
        when(eventStore.find(eventName)).thenReturn(Optional.of(details));
        when(eventStore.incrementClaimed(eventName)).thenReturn(true);

        eventService.claimPrize(eventName);

        ArgumentCaptor<String> writeCaptor = ArgumentCaptor.forClass(String.class);
        verify(opsForValue).set(eq(key), writeCaptor.capture());
        String writtenJson = writeCaptor.getValue();

        assertTrue(writtenJson.contains("\"claimedPrizes\":6"),
            "claimedPrizes should be present — was: " + writtenJson);

        // Every CurrencyDetails field must survive serialization — the regression guard.
        assertTrue(writtenJson.contains("\"eGifterProductId\":\"PROD-USD-1\""),
            "USD eGifterProductId must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"eGifterProductId\":\"PROD-EUR-1\""),
            "EUR eGifterProductId must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"prizeValue\":25"),
            "USD prizeValue must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"prizeValue\":22"),
            "EUR prizeValue must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"regions\":[\"US\"]"),
            "USD regions must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"regions\":[\"DE\",\"FR\"]"),
            "EUR regions must survive — was: " + writtenJson);

        // The claim window is per currency as of 4.5.0. Dropping it here would leave the mirrored
        // event unclaimable if a rollback ever read it back out of Redis.
        assertTrue(writtenJson.contains("\"claimStartDate\":\"2020-01-02T00:00:00Z\""),
            "USD claimStartDate must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"claimEndDate\":\"2099-12-30T00:00:00Z\""),
            "USD claimEndDate must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"claimStartDate\":\"2020-01-03T00:00:00Z\""),
            "EUR claimStartDate must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"claimEndDate\":\"2099-12-29T00:00:00Z\""),
            "EUR claimEndDate must survive — was: " + writtenJson);

        // The legacy event-level pair is read-only compatibility state; it must never be written back.
        assertFalse(writtenJson.contains("prizeClaimStartDate"),
            "the legacy event-level window must not be serialized — was: " + writtenJson);
        assertFalse(writtenJson.contains("prizeClaimEndDate"),
            "the legacy event-level window must not be serialized — was: " + writtenJson);
    }
}
