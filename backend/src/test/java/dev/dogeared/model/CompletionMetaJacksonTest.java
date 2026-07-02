package dev.dogeared.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Round-trips CompletionMeta through the SAME tools.jackson ObjectMapper that
 * RedisJsonService uses (JsonMapper.builder().build()), and pins the legacy
 * back-compat contract: a meta record written before these fields existed — or
 * an OWASP-ordering completion that never recorded any — must read back as null,
 * not 0, so the leaderboard renders its placeholder instead of a bogus score.
 */
class CompletionMetaJacksonTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void roundTrip_preserves_maxLevel_and_messages() throws Exception {
        CompletionMeta meta = new CompletionMeta(4, 12);

        String json = mapper.writeValueAsString(meta);
        assertTrue(json.contains("\"maxLevel\":4"), "maxLevel must be on the wire — was: " + json);
        assertTrue(json.contains("\"messages\":12"), "messages must be on the wire — was: " + json);

        CompletionMeta reread = mapper.readValue(json, CompletionMeta.class);
        assertEquals(4, reread.getMaxLevel());
        assertEquals(12, reread.getMessages());
    }

    @Test
    void legacy_empty_json_deserializes_fields_to_null() throws Exception {
        CompletionMeta meta = mapper.readValue("{}", CompletionMeta.class);
        assertNull(meta.getMaxLevel());
        assertNull(meta.getMessages());
    }
}
