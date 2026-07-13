package dev.dogeared.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression guards around CurrencyDetails.eGifterProductId Jackson 3 serialization.
 *
 * Background: the getter/setter pair is named geteGifterProductId / seteGifterProductId
 * (lowercase 'e' after "get"/"set"). That violates strict JavaBean naming, and Jackson 3's
 * default introspector silently drops the property on serialization — confirmed via local
 * probe: an unannotated mirror class writes {} for any value of the field. The
 * @JsonProperty("eGifterProductId") on the field (added in v2.3.2) is what makes
 * Jackson 3 see the property at all and pin its wire name. These tests fail fast if
 * that annotation regresses.
 */
class EventDetailsJacksonTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void roundTrip_preserves_eGifterProductId() throws Exception {
        EventDetails.CurrencyDetails cd = new EventDetails.CurrencyDetails();
        cd.seteGifterProductId("PROD-123");
        cd.setPrizeValue(50);
        cd.setRegions(List.of("US"));
        EventDetails ed = new EventDetails();
        ed.setCurrencies(Map.of("USD", cd));

        String json = mapper.writeValueAsString(ed);
        assertTrue(json.contains("\"eGifterProductId\":\"PROD-123\""),
            "wire name must be 'eGifterProductId' — was: " + json);

        EventDetails reread = mapper.readValue(json, EventDetails.class);
        assertEquals("PROD-123", reread.getCurrencies().get("USD").geteGifterProductId());
    }

    @Test
    void deserializes_existing_redis_payload_with_eGifterProductId_wire_name() throws Exception {
        // Mirrors the canonical wire format of an event written by Jackson 2 (pre-v2.2.0)
        // or by Jackson 3 v2.3.2+ (with the @JsonProperty pin). If this regresses, every
        // existing event in Redis stops returning a productId on read.
        String redisJson = """
            {
              "currencies": {
                "USD": {
                  "eGifterProductId": "REDIS-PROD-99",
                  "prizeValue": 25,
                  "regions": ["US"]
                }
              }
            }
            """;
        EventDetails ed = mapper.readValue(redisJson, EventDetails.class);
        assertEquals("REDIS-PROD-99", ed.getCurrencies().get("USD").geteGifterProductId());
    }

    /**
     * The 5-arg constructor is auto-detected as a Jackson creator, so its parameters
     * (maxPrizes, claimedPrizes, startDate, endDate, timezone) are handed null when absent --
     * a field initializer on any of them would NOT survive deserialization, only
     * {@code new EventDetails()}. Fields outside the constructor do keep their initializers.
     * Pinned because that asymmetry is invisible at the field declaration.
     */
    @Test
    void constructorParameters_get_null_when_absent_but_other_fields_keep_their_defaults()
            throws Exception {
        EventDetails ed = mapper.readValue("{\"maxPrizes\": 50}", EventDetails.class);

        assertNull(ed.getClaimedPrizes());
        assertEquals(20, ed.getLeaderboardRefresh());
        assertEquals(true, ed.getLeaderboardQrCode());
    }

    @Test
    void claimedPrizes_round_trips_a_stored_count() throws Exception {
        EventDetails ed = mapper.readValue("{\"claimedPrizes\": 17}", EventDetails.class);
        assertEquals(17, ed.getClaimedPrizes());
    }
}
