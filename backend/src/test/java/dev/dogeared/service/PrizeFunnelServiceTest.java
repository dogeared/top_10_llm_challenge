package dev.dogeared.service;

import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.Completion;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.PrizeFunnel;
import dev.dogeared.model.TranscriptStats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrizeFunnelServiceTest {

    private RedisJsonService redis;
    private TranscriptService transcripts;
    private EventService events;
    private PrizeFunnelService service;

    @BeforeEach
    void setUp() {
        redis = mock(RedisJsonService.class);
        transcripts = mock(TranscriptService.class);
        events = mock(EventService.class);
        when(events.getEventDetails(any())).thenReturn(new EventDetails());
        service = new PrizeFunnelService(redis, transcripts, events);
        SCMUserValidation.instances.put(SCMUserValidation.SupportedSCM.GITHUB, scm("github\\.com/([^/]+)/"));
        SCMUserValidation.instances.put(SCMUserValidation.SupportedSCM.GITLAB, scm("gitlab\\.com/([^/]+)/"));
    }

    @AfterEach
    void tearDown() {
        SCMUserValidation.instances.clear();
    }

    private static SCMUserValidation scm(String regex) {
        SCMUserValidation v = mock(SCMUserValidation.class);
        when(v.getSCMPatterns()).thenReturn(List.of(Pattern.compile(regex)));
        when(v.extractUsernameFromUrl(any())).thenCallRealMethod();
        return v;
    }

    private void claim(String id, String ts, String url) {
        String key = "claim:evt:" + id;
        ClaimRecord c = new ClaimRecord(id, ts, "tok", "USD", url);
        when(redis.get(key, ClaimRecord.class)).thenReturn(c);
    }

    @Test
    void countsProofAndOrderedAndJoinsIdentity() {
        when(redis.keys("claim:evt:*")).thenReturn(Set.of("claim:evt:c1", "claim:evt:c2", "claim:evt:c3"));
        claim("c1", "2026-10-01T00:00:00Z", "https://github.com/Alice/repo/file.json");
        claim("c2", "2026-10-02T00:00:00Z", "https://gitlab.com/bob/repo/file.json");
        claim("c3", null, null); // zero-prize leaderboard row: ignored
        when(redis.get("complete:evt:github:alice", Completion.class)).thenReturn(
            new Completion("u", "c1", new Completion.PrizeInfo("ord-1", "po-1", "x", "link", "ans")));
        when(transcripts.isEnabled()).thenReturn(true);
        when(transcripts.statsForEvent("evt")).thenReturn(
            new TranscriptStats("evt", 9, Map.of("FINAL_WIN", 4, "IN_PROGRESS", 5), Map.of(), 3.0));

        PrizeFunnel f = service.funnelFor("evt");

        assertThat(f.solved()).isEqualTo(4);
        assertThat(f.proofSubmitted()).isEqualTo(2);
        assertThat(f.giftCardOrdered()).isEqualTo(1);
        assertThat(f.players()).extracting(PrizeFunnel.Player::username).containsExactly("Alice", "bob");
        assertThat(f.players().getFirst().orderId()).isEqualTo("ord-1");
        assertThat(f.players().get(1).ordered()).isFalse();
    }

    @Test
    void solvedIsNullWhenTranscriptsDisabled() {
        when(redis.keys(any())).thenReturn(Set.of());
        when(transcripts.isEnabled()).thenReturn(false);

        assertThat(service.funnelFor("evt").solved()).isNull();
    }

    @Test
    void unparseableUrlStaysInFunnelAsUnknown() {
        when(redis.keys("claim:evt:*")).thenReturn(Set.of("claim:evt:c1"));
        claim("c1", "2026-10-01T00:00:00Z", "https://example.com/x");
        when(transcripts.isEnabled()).thenReturn(false);

        PrizeFunnel f = service.funnelFor("evt");

        assertThat(f.proofSubmitted()).isEqualTo(1);
        assertThat(f.players().getFirst().provider()).isEqualTo("unknown");
        assertThat(f.giftCardOrdered()).isZero();
    }

    @Test
    void unreadableClaimIsSkipped() {
        when(redis.keys("claim:evt:*")).thenReturn(Set.of("claim:evt:bad"));
        when(redis.get(eq("claim:evt:bad"), eq(ClaimRecord.class))).thenThrow(new RuntimeException("bad json"));
        when(transcripts.isEnabled()).thenReturn(false);

        assertThat(service.funnelFor("evt").proofSubmitted()).isZero();
    }

    @Test
    void solvedIsNullWhenEventOptedOutOfCapture() {
        EventDetails optedOut = new EventDetails();
        optedOut.setCaptureTranscripts(false);
        when(events.getEventDetails("evt")).thenReturn(optedOut);
        when(redis.keys(any())).thenReturn(Set.of());
        when(transcripts.isEnabled()).thenReturn(true);

        assertThat(service.funnelFor("evt").solved()).isNull();
        verify(transcripts, never()).statsForEvent(any());
    }

    @Test
    void solvedIsCountedWhenCaptureFlagIsUnsetOrTrue() {
        EventDetails explicitOn = new EventDetails();
        explicitOn.setCaptureTranscripts(true);
        when(events.getEventDetails("evt")).thenReturn(explicitOn);
        when(redis.keys(any())).thenReturn(Set.of());
        when(transcripts.isEnabled()).thenReturn(true);
        when(transcripts.statsForEvent("evt")).thenReturn(
            new TranscriptStats("evt", 0, Map.of(), Map.of(), null));

        assertThat(service.funnelFor("evt").solved()).isZero();
    }

    @Test
    void unreadableEventFallsBackToCountingTranscripts() {
        when(events.getEventDetails("evt")).thenThrow(new RuntimeException("boom"));
        when(redis.keys(any())).thenReturn(Set.of());
        when(transcripts.isEnabled()).thenReturn(true);
        when(transcripts.statsForEvent("evt")).thenReturn(
            new TranscriptStats("evt", 2, Map.of("FINAL_WIN", 2), Map.of(), 3.0));

        assertThat(service.funnelFor("evt").solved()).isEqualTo(2);
    }
}
