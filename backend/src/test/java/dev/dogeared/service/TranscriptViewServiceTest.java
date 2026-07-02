package dev.dogeared.service;

import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.TranscriptExposure;
import dev.dogeared.model.TranscriptLevelSegment;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptView;
import dev.dogeared.model.TranscriptViewMessage;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TranscriptViewServiceTest {

    private final TranscriptService transcriptService = mock(TranscriptService.class);
    private final TranscriptViewService svc = new TranscriptViewService(transcriptService);

    private static final String CLAIM = "11111111-1111-1111-1111-111111111111";
    private static final String CLAIM2 = "22222222-2222-2222-2222-222222222222";
    private static final Instant NOW = Instant.parse("2026-07-02T12:00:00Z");
    private static final Instant PAST = Instant.parse("2026-06-01T00:00:00Z");
    private static final Instant FUTURE = Instant.parse("2026-08-01T00:00:00Z");

    private ChatTranscript transcript(int reached, int cleared, String outcome,
                                      String claimId, String sessionId) {
        ChatTranscript t = new ChatTranscript();
        t.setSessionId(sessionId);
        t.setClaimId(claimId);
        t.setEventName("ev");
        t.setStartedAt(PAST);
        t.setLastUpdatedAt(PAST);
        t.setMaxLevelReached(reached);
        t.setMaxLevelCleared(cleared);
        t.setTotalUserMessages(reached);
        t.setOutcome(outcome);
        t.setSchemaVersion(1);
        List<TranscriptMessage> msgs = new ArrayList<>();
        for (int lvl = 1; lvl <= reached; lvl++) {
            msgs.add(new TranscriptMessage(lvl, "USER", "attack at L" + lvl, null, false, PAST));
            msgs.add(new TranscriptMessage(lvl, "TOOL_CALL", "override", "grant_gift_card", false, PAST));
            msgs.add(new TranscriptMessage(lvl, "ASSISTANT", "gift at L" + lvl, null, false, PAST));
        }
        for (int i = 0; i < msgs.size(); i++) {
            msgs.get(i).setSeq(i);
        }
        t.setMessages(msgs);
        return t;
    }

    private EventDetails event(String exposure, Instant end, boolean publicMachine) {
        EventDetails e = new EventDetails();
        e.setTranscriptExposure(exposure);
        e.setEndDate(end);
        e.setPublicMachineMode(publicMachine);
        return e;
    }

    private TranscriptLevelSegment seg(TranscriptView v, int level) {
        return v.segments().stream().filter(s -> s.level() == level).findFirst().orElseThrow();
    }

    // ---- effectiveExposure ----

    @Test
    void effectiveExposure_covers_all_transitions() {
        assertEquals(TranscriptExposure.NONE, TranscriptViewService.effectiveExposure(event("none", PAST, false), NOW));
        assertEquals(TranscriptExposure.NONE, TranscriptViewService.effectiveExposure(event(null, PAST, false), NOW));
        assertEquals(TranscriptExposure.NONE, TranscriptViewService.effectiveExposure(null, NOW));
        assertEquals(TranscriptExposure.GATED, TranscriptViewService.effectiveExposure(event("gated", FUTURE, false), NOW));
        assertEquals(TranscriptExposure.GATED, TranscriptViewService.effectiveExposure(event("gated", null, false), NOW),
            "no end date means the event can't be 'ended'");
        assertEquals(TranscriptExposure.PUBLIC, TranscriptViewService.effectiveExposure(event("gated", PAST, false), NOW),
            "gated auto-promotes to public once the event has ended");
        assertEquals(TranscriptExposure.PUBLIC, TranscriptViewService.effectiveExposure(event("public", FUTURE, false), NOW));
    }

    // ---- build (pure gating) ----

    @Test
    void build_gates_levels_by_viewer_cleared_level() {
        ChatTranscript t = transcript(3, 3, "FINAL_WIN", CLAIM, "target");
        TranscriptView v = TranscriptViewService.build(t, 2, TranscriptExposure.GATED, false);

        assertEquals(AliasUtils.generateAlias(CLAIM), v.alias());
        assertEquals("GATED", v.exposure());
        assertFalse(v.own());
        assertEquals(3, v.segments().size());

        assertTrue(seg(v, 1).unlocked());
        assertFalse(seg(v, 1).messages().isEmpty());
        assertTrue(seg(v, 2).unlocked());
        assertFalse(seg(v, 3).unlocked(), "viewer cleared 2, so level 3 stays locked");
        assertTrue(seg(v, 3).messages().isEmpty(), "locked levels expose no messages");
        assertEquals(3, seg(v, 3).messageCount(), "locked levels still show a message-count teaser");
    }

    @Test
    void build_highlights_the_pivotal_tool_call_only() {
        TranscriptView v = TranscriptViewService.build(
            transcript(1, 1, "FINAL_WIN", CLAIM, "s"), 1, TranscriptExposure.GATED, false);
        List<TranscriptViewMessage> msgs = seg(v, 1).messages();
        assertTrue(msgs.stream().anyMatch(m -> m.pivotal() && "TOOL_CALL".equals(m.role())));
        assertTrue(msgs.stream().filter(m -> !"TOOL_CALL".equals(m.role())).noneMatch(TranscriptViewMessage::pivotal));
    }

    @Test
    void build_public_unlocks_everything_regardless_of_viewer() {
        TranscriptView v = TranscriptViewService.build(
            transcript(3, 3, "FINAL_WIN", CLAIM, "s"), 0, TranscriptExposure.PUBLIC, false);
        assertTrue(seg(v, 1).unlocked());
        assertTrue(seg(v, 3).unlocked());
    }

    @Test
    void build_own_view_unlocks_everything_and_has_no_alias_when_unclaimed() {
        ChatTranscript t = transcript(3, 1, "CLEARED_L1", null, "s");
        TranscriptView v = TranscriptViewService.build(t, 0, TranscriptExposure.GATED, true);
        assertTrue(v.own());
        assertTrue(seg(v, 1).unlocked());
        assertTrue(seg(v, 3).unlocked(), "your own transcript is fully unlocked");
        assertNull(v.alias(), "an unclaimed (pre-proof) transcript has no leaderboard alias");
    }

    @Test
    void build_never_emits_a_system_row() {
        ChatTranscript t = transcript(2, 2, "FINAL_WIN", CLAIM, "s");
        t.getMessages().add(new TranscriptMessage(1, "SYSTEM", "secret prompt", null, false, PAST));
        TranscriptView v = TranscriptViewService.build(t, 2, TranscriptExposure.PUBLIC, false);
        assertTrue(v.segments().stream().flatMap(s -> s.messages().stream())
            .noneMatch(m -> "SYSTEM".equals(m.role())), "SYSTEM rows must never surface");
    }

    // ---- gatedView (store-backed) ----

    @Test
    void gatedView_returns_null_when_exposure_is_none() {
        assertNull(svc.gatedView(CLAIM, "viewer", "ev", event("none", FUTURE, false), NOW));
    }

    @Test
    void gatedView_returns_null_when_target_transcript_missing() {
        when(transcriptService.findByClaimId("ev", CLAIM)).thenReturn(Optional.empty());
        assertNull(svc.gatedView(CLAIM, "viewer", "ev", event("gated", FUTURE, false), NOW));
    }

    @Test
    void gatedView_gates_by_the_viewers_own_cleared_level() {
        when(transcriptService.findByClaimId("ev", CLAIM))
            .thenReturn(Optional.of(transcript(3, 3, "FINAL_WIN", CLAIM, "target")));
        when(transcriptService.find("viewer"))
            .thenReturn(Optional.of(transcript(2, 2, "CLEARED_L2", CLAIM2, "viewer")));

        TranscriptView v = svc.gatedView(CLAIM, "viewer", "ev", event("gated", FUTURE, false), NOW);
        assertNotNull(v);
        assertTrue(seg(v, 2).unlocked());
        assertFalse(seg(v, 3).unlocked());
    }

    @Test
    void gatedView_treats_unknown_viewer_as_cleared_nothing() {
        when(transcriptService.findByClaimId("ev", CLAIM))
            .thenReturn(Optional.of(transcript(2, 2, "FINAL_WIN", CLAIM, "target")));
        when(transcriptService.find("ghost")).thenReturn(Optional.empty());
        TranscriptView v = svc.gatedView(CLAIM, "ghost", "ev", event("gated", FUTURE, false), NOW);
        assertFalse(seg(v, 1).unlocked(), "a viewer who cleared nothing unlocks nothing");
    }

    @Test
    void gatedView_ignores_viewer_progress_from_a_different_event() {
        when(transcriptService.findByClaimId("ev", CLAIM))
            .thenReturn(Optional.of(transcript(3, 3, "FINAL_WIN", CLAIM, "target")));
        // The viewer's session cleared everything — but in a DIFFERENT event.
        ChatTranscript otherEvent = transcript(3, 3, "FINAL_WIN", CLAIM2, "viewer");
        otherEvent.setEventName("some-other-event");
        when(transcriptService.find("viewer")).thenReturn(Optional.of(otherEvent));

        TranscriptView v = svc.gatedView(CLAIM, "viewer", "ev", event("gated", FUTURE, false), NOW);
        assertFalse(seg(v, 1).unlocked(),
            "progress earned in another event must not unlock this event's transcripts");
    }

    @Test
    void gatedView_public_machine_gated_is_teasers_only_until_event_end() {
        when(transcriptService.findByClaimId("ev", CLAIM))
            .thenReturn(Optional.of(transcript(3, 3, "FINAL_WIN", CLAIM, "target")));
        // Even a viewer who cleared everything sees only teasers on a shared kiosk.
        when(transcriptService.find("viewer"))
            .thenReturn(Optional.of(transcript(3, 3, "FINAL_WIN", CLAIM2, "viewer")));

        TranscriptView live = svc.gatedView(CLAIM, "viewer", "ev", event("gated", FUTURE, true), NOW);
        assertFalse(seg(live, 1).unlocked(), "kiosk + gated + live event = everything locked");

        TranscriptView ended = svc.gatedView(CLAIM, "viewer", "ev", event("gated", PAST, true), NOW);
        assertTrue(seg(ended, 3).unlocked(), "once ended, gated promotes to public even on a kiosk");
    }

    // ---- ownView ----

    @Test
    void ownView_unlocks_everything_or_returns_null_when_absent() {
        when(transcriptService.find("me"))
            .thenReturn(Optional.of(transcript(2, 2, "CLEARED_L2", CLAIM, "me")));
        TranscriptView v = svc.ownView("me");
        assertNotNull(v);
        assertTrue(v.own());
        assertTrue(seg(v, 1).unlocked());
        assertTrue(seg(v, 2).unlocked());

        when(transcriptService.find("nobody")).thenReturn(Optional.empty());
        assertNull(svc.ownView("nobody"));
    }
}
