package dev.dogeared.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RedisJsonService has no dedicated unit test elsewhere — TokenService/EventService/
 * ChallengeCache tests all mock it out rather than exercising the real
 * implementation. Uses a REAL Jackson 3 {@link ObjectMapper} for the
 * serialize/deserialize happy paths (so this also guards against Jackson 3
 * regressions), and a mocked {@link ObjectMapper} only where a serialization
 * failure needs to be forced.
 */
@ExtendWith(MockitoExtension.class)
class RedisJsonServiceTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private final ObjectMapper realMapper = JsonMapper.builder().build();

    private RedisJsonService service;

    @BeforeEach
    void setUp() {
        service = new RedisJsonService(redisTemplate, realMapper);
    }

    // --- get(key, Class) ---

    @Test
    void get_returnsNull_whenKeyIsAbsent() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("k")).thenReturn(null);

        assertNull(service.get("k", Sample.class));
    }

    @Test
    void get_deserializesStoredJson() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("k")).thenReturn("{\"name\":\"alice\",\"age\":30}");

        Sample result = service.get("k", Sample.class);

        assertNotNull(result);
        assertEquals("alice", result.name);
        assertEquals(30, result.age);
    }

    @Test
    void get_wrapsDeserializationFailureAsRuntimeException() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("k")).thenReturn("{not valid json");

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.get("k", Sample.class));

        assertTrue(ex.getMessage().contains("Failed to deserialize JSON from Redis for key: k"));
        assertNotNull(ex.getCause());
    }

    // --- get(key, TypeReference) ---

    @Test
    void getWithTypeReference_returnsNull_whenKeyIsAbsent() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("list-key")).thenReturn(null);

        assertNull(service.get("list-key", new TypeReference<List<Integer>>() {}));
    }

    @Test
    void getWithTypeReference_deserializesStoredJson() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("list-key")).thenReturn("[1,2,3]");

        List<Integer> result = service.get("list-key", new TypeReference<List<Integer>>() {});

        assertEquals(List.of(1, 2, 3), result);
    }

    @Test
    void getWithTypeReference_wrapsDeserializationFailureAsRuntimeException() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("list-key")).thenReturn("not json at all");

        RuntimeException ex = assertThrows(RuntimeException.class,
            () -> service.get("list-key", new TypeReference<List<Integer>>() {}));

        assertTrue(ex.getMessage().contains("Failed to deserialize JSON from Redis for key: list-key"));
    }

    // --- set(key, value) ---

    @Test
    void set_serializesAndStoresValue() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        service.set("k", new Sample("bob", 42));

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq("k"), jsonCaptor.capture());
        assertTrue(jsonCaptor.getValue().contains("\"name\":\"bob\""));
        assertTrue(jsonCaptor.getValue().contains("\"age\":42"));
    }

    @Test
    void set_wrapsSerializationFailureAsRuntimeException() {
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any())).thenThrow(new TestJacksonException("boom"));
        RedisJsonService failingService = new RedisJsonService(redisTemplate, failingMapper);

        RuntimeException ex = assertThrows(RuntimeException.class,
            () -> failingService.set("k", new Sample("x", 1)));

        assertTrue(ex.getMessage().contains("Failed to serialize object to JSON for key: k"));
        assertNotNull(ex.getCause());
    }

    // --- set(key, value, timeout, unit) ---

    @Test
    void setWithExpiration_serializesAndStoresValueWithTtl() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        service.set("k", new Sample("carol", 7), 500L, TimeUnit.MILLISECONDS);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq("k"), jsonCaptor.capture(), eq(500L), eq(TimeUnit.MILLISECONDS));
        assertTrue(jsonCaptor.getValue().contains("\"name\":\"carol\""));
    }

    @Test
    void setWithExpiration_wrapsSerializationFailureAsRuntimeException() {
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any())).thenThrow(new TestJacksonException("boom"));
        RedisJsonService failingService = new RedisJsonService(redisTemplate, failingMapper);

        RuntimeException ex = assertThrows(RuntimeException.class,
            () -> failingService.set("k", new Sample("x", 1), 100L, TimeUnit.SECONDS));

        assertTrue(ex.getMessage().contains("Failed to serialize object to JSON for key: k"));
    }

    // --- hasKey ---

    @Test
    void hasKey_true() {
        when(redisTemplate.hasKey("k")).thenReturn(true);
        assertTrue(service.hasKey("k"));
    }

    @Test
    void hasKey_false() {
        when(redisTemplate.hasKey("k")).thenReturn(false);
        assertFalse(service.hasKey("k"));
    }

    @Test
    void hasKey_treatsNullAsFalse() {
        when(redisTemplate.hasKey("k")).thenReturn(null);
        assertFalse(service.hasKey("k"));
    }

    // --- keys ---

    @Test
    @SuppressWarnings("unchecked")
    void keys_scansAndCollectsMatchingKeysViaCursor() {
        Cursor<String> cursor = mock(Cursor.class);
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);
        doAnswer(invocation -> {
            Consumer<String> consumer = invocation.getArgument(0);
            consumer.accept("event:a");
            consumer.accept("event:b");
            return null;
        }).when(cursor).forEachRemaining(any());

        Set<String> result = service.keys("event:*");

        assertEquals(Set.of("event:a", "event:b"), result);
        verify(cursor).close();
    }

    // --- delete ---

    @Test
    void delete_delegatesToRedisTemplate() {
        service.delete("k");

        verify(redisTemplate).delete("k");
    }

    /** Concrete, test-only subclass — JacksonException's constructors are protected. */
    private static final class TestJacksonException extends JacksonException {
        TestJacksonException(String message) {
            super(message);
        }
    }

    public static final class Sample {
        public String name;
        public int age;

        public Sample() {}

        public Sample(String name, int age) {
            this.name = name;
            this.age = age;
        }
    }
}
