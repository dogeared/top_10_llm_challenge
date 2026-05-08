package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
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

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Round-trip test that exercises EventService.claimPrize through a REAL
 * RedisJsonService + Jackson 3 ObjectMapper. The existing EventServiceTest
 * mocks redisJsonService directly, which bypasses Jackson entirely — that
 * test gap is what allowed the v2.2.0 silent-drop-of-eGifterProductId
 * regression to ship undetected.
 *
 * If a future change causes any CurrencyDetails field to silently drop on
 * write (e.g. someone removes the @JsonProperty annotation, or Jackson
 * changes its property-discovery rules), this test fails fast.
 */
@ExtendWith(MockitoExtension.class)
class EventServiceJacksonRoundTripTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> opsForValue;

    @Mock
    private ConfigProperties configProperties;

    private EventService eventService;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(opsForValue);
        ObjectMapper mapper = JsonMapper.builder().build();
        RedisJsonService realJsonService = new RedisJsonService(redisTemplate, mapper);
        eventService = new EventService(realJsonService, configProperties);
    }

    @Test
    void claimPrize_preserves_currencyDetails_through_jackson_roundtrip() {
        String eventName = "round-trip-event";
        String key = "event:" + eventName;

        // Mirrors a healthy event in Redis (Jackson 2 wire format, or Jackson 3
        // post-v2.3.2). Past startDate, future endDate so getValidatedEventDetails
        // accepts the event regardless of when this test runs.
        String storedJson = """
            {
              "maxPrizes": 100,
              "claimedPrizes": 5,
              "startDate": "2020-01-01T00:00:00Z",
              "endDate": "2099-12-31T23:59:59Z",
              "timezone": "UTC",
              "currencies": {
                "USD": {
                  "eGifterProductId": "PROD-USD-1",
                  "prizeValue": 25,
                  "regions": ["US"]
                },
                "EUR": {
                  "eGifterProductId": "PROD-EUR-1",
                  "prizeValue": 22,
                  "regions": ["DE", "FR"]
                }
              }
            }
            """;

        when(opsForValue.get(key)).thenReturn(storedJson);

        eventService.claimPrize(eventName);

        ArgumentCaptor<String> writeCaptor = ArgumentCaptor.forClass(String.class);
        verify(opsForValue).set(eq(key), writeCaptor.capture());
        String writtenJson = writeCaptor.getValue();

        // claimedPrizes was incremented (the actual mutation)
        assertTrue(writtenJson.contains("\"claimedPrizes\":6"),
            "claimedPrizes should have been incremented to 6 — was: " + writtenJson);

        // Every CurrencyDetails field must survive — this is the regression guard
        assertTrue(writtenJson.contains("\"eGifterProductId\":\"PROD-USD-1\""),
            "USD eGifterProductId must survive round-trip — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"eGifterProductId\":\"PROD-EUR-1\""),
            "EUR eGifterProductId must survive round-trip — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"prizeValue\":25"),
            "USD prizeValue must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"prizeValue\":22"),
            "EUR prizeValue must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"regions\":[\"US\"]"),
            "USD regions must survive — was: " + writtenJson);
        assertTrue(writtenJson.contains("\"regions\":[\"DE\",\"FR\"]"),
            "EUR regions must survive — was: " + writtenJson);
    }
}
