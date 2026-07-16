package dev.dogeared.util;

import dev.dogeared.event.EventStore;
import dev.dogeared.model.EventDetails;
import dev.dogeared.service.RedisJsonService;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The Redis→Postgres backfill (menu option 14). Copies each {@code event:*} into the EventStore,
 * idempotently (EventStore.save is an upsert), skipping unreadable keys.
 */
class EventUtilBackfillTest {

    @SuppressWarnings("unchecked")
    private final RedisTemplate<String, String> redisTemplate = mock(RedisTemplate.class);
    private final RedisJsonService redisJsonService = mock(RedisJsonService.class);
    private final EventStore eventStore = mock(EventStore.class);

    private EventUtil newUtil() {
        // Constructor only assigns fields; the backfill uses just these three collaborators.
        return new EventUtil(redisJsonService, redisTemplate, eventStore, null, null, null, null, null);
    }

    @Test
    void sanitizeJdbcUrl_stripsCredentialsFromTheDatasourceUrl() {
        // Heroku puts user/password in the query string.
        assertThat(EventUtil.sanitizeJdbcUrl(
            "jdbc:postgresql://host.rds.amazonaws.com:5432/d52?sslmode=require&user=u&password=p"))
            .isEqualTo("jdbc:postgresql://host.rds.amazonaws.com:5432/d52");
        // Some URLs put userinfo in the authority.
        assertThat(EventUtil.sanitizeJdbcUrl("jdbc:postgresql://u:p@host:5432/db"))
            .isEqualTo("jdbc:postgresql://host:5432/db");
        assertThat(EventUtil.sanitizeJdbcUrl(null)).isEqualTo("(none)");
    }

    @Test
    void copiesEachReadableEventIntoPostgres_skippingUnreadableOnes() {
        EventDetails a = new EventDetails();
        EventDetails b = new EventDetails();
        when(redisTemplate.keys("event:*")).thenReturn(Set.of("event:a", "event:b", "event:bad"));
        when(redisJsonService.get("event:a", EventDetails.class)).thenReturn(a);
        when(redisJsonService.get("event:b", EventDetails.class)).thenReturn(b);
        when(redisJsonService.get("event:bad", EventDetails.class)).thenReturn(null);   // unreadable

        int[] result = newUtil().copyEventsRedisToPostgres();

        assertThat(result).containsExactly(2, 3);   // [copied, total]
        verify(eventStore).save("a", a);
        verify(eventStore).save("b", b);
        verify(eventStore, never()).save(eq("bad"), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void handlesAnEmptyRedis() {
        when(redisTemplate.keys("event:*")).thenReturn(Set.of());

        assertThat(newUtil().copyEventsRedisToPostgres()).containsExactly(0, 0);
    }
}
