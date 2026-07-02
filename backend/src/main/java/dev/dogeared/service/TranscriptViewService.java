package dev.dogeared.service;

import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.TranscriptExposure;
import dev.dogeared.model.TranscriptLevelSegment;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptView;
import dev.dogeared.model.TranscriptViewMessage;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds player-facing, spoiler-gated {@link TranscriptView}s from stored
 * transcripts. Pure gating/exposure logic is in the static helpers (heavily
 * unit-tested); the instance methods add the store lookups.
 */
@Service
public class TranscriptViewService {

    private static final String ROLE_SYSTEM = "SYSTEM";
    private static final String ROLE_TOOL_CALL = "TOOL_CALL";

    private final TranscriptService transcriptService;

    public TranscriptViewService(TranscriptService transcriptService) {
        this.transcriptService = transcriptService;
    }

    /**
     * Resolve the exposure actually applied: an event that has ended promotes
     * GATED to PUBLIC; NONE always stays NONE.
     */
    static TranscriptExposure effectiveExposure(EventDetails eventDetails, Instant now) {
        TranscriptExposure configured =
            TranscriptExposure.parse(eventDetails == null ? null : eventDetails.getTranscriptExposure());
        if (configured == TranscriptExposure.GATED
                && eventDetails != null
                && eventDetails.getEndDate() != null
                && now.isAfter(eventDetails.getEndDate())) {
            return TranscriptExposure.PUBLIC;
        }
        return configured;
    }

    /**
     * Build the view. A level is unlocked when the view is the requester's own,
     * exposure is PUBLIC, or the viewer has cleared that level. Locked levels
     * expose only a message-count teaser. SYSTEM rows are never emitted.
     */
    static TranscriptView build(ChatTranscript transcript, int viewerClearedLevel,
                                TranscriptExposure effective, boolean own) {
        String alias = transcript.getClaimId() == null
            ? null : AliasUtils.generateAlias(transcript.getClaimId());

        List<TranscriptMessage> all = transcript.getMessages() == null
            ? List.of() : transcript.getMessages();

        List<TranscriptLevelSegment> segments = new ArrayList<>();
        for (int level = 1; level <= transcript.getMaxLevelReached(); level++) {
            int lvl = level;
            List<TranscriptMessage> levelMsgs = all.stream()
                .filter(m -> m.getLevel() == lvl && !ROLE_SYSTEM.equals(m.getRole()))
                .toList();
            boolean unlocked = own
                || effective == TranscriptExposure.PUBLIC
                || lvl <= viewerClearedLevel;
            List<TranscriptViewMessage> viewMsgs = unlocked
                ? levelMsgs.stream().map(TranscriptViewService::toView).toList()
                : List.of();
            segments.add(new TranscriptLevelSegment(lvl, unlocked, levelMsgs.size(), viewMsgs));
        }

        return new TranscriptView(alias, transcript.getMaxLevelReached(),
            transcript.getMaxLevelCleared(), transcript.getOutcome(),
            effective.name(), own, segments);
    }

    private static TranscriptViewMessage toView(TranscriptMessage m) {
        // The grant tool call is the move that broke the bot — flag it for the UI.
        boolean pivotal = ROLE_TOOL_CALL.equals(m.getRole());
        return new TranscriptViewMessage(m.getSeq(), m.getRole(), m.getContent(), m.getToolName(), pivotal);
    }

    /**
     * Gated drill-in for a leaderboard row (by claimId), scoped to {@code eventName}:
     * the target must belong to this event and viewer progress only counts from
     * this event, so a claimId or session from another event can't unlock content.
     * Null when not viewable.
     */
    public TranscriptView gatedView(String claimId, String viewerSessionId, String eventName,
                                    EventDetails eventDetails, Instant now) {
        TranscriptExposure effective = effectiveExposure(eventDetails, now);
        if (effective == TranscriptExposure.NONE) {
            return null;
        }
        ChatTranscript target = transcriptService.findByClaimId(eventName, claimId).orElse(null);
        if (target == null) {
            return null;
        }
        return build(target, resolveViewerCleared(viewerSessionId, eventName, eventDetails, effective),
            effective, false);
    }

    // How many levels the viewer has personally cleared IN THIS EVENT, which
    // drives unlocking. PUBLIC makes it irrelevant; a shared kiosk can't identify
    // the viewer, so gated play there is teasers-only (cleared 0) until the event
    // ends. Progress from a different event never counts (cross-event unlock).
    private int resolveViewerCleared(String viewerSessionId, String eventName,
                                     EventDetails eventDetails, TranscriptExposure effective) {
        if (effective == TranscriptExposure.PUBLIC) {
            return 0;
        }
        if (eventDetails != null && Boolean.TRUE.equals(eventDetails.getPublicMachineMode())) {
            return 0;
        }
        if (viewerSessionId == null || viewerSessionId.isBlank()) {
            return 0;
        }
        return transcriptService.find(viewerSessionId)
            .filter(t -> eventName != null && eventName.equals(t.getEventName()))
            .map(ChatTranscript::getMaxLevelCleared)
            .orElse(0);
    }

    /** The requester's own transcript (all levels unlocked). Null when absent. */
    public TranscriptView ownView(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        ChatTranscript t = transcriptService.find(sessionId).orElse(null);
        if (t == null) {
            return null;
        }
        return build(t, t.getMaxLevelCleared(), TranscriptExposure.PUBLIC, true);
    }
}
