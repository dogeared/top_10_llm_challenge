package dev.dogeared.controller;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.TranscriptView;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.TranscriptViewService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Read-only, spoiler-gated transcript views that power the leaderboard drill-in
 * ("how did they beat it?") and a player's own "replay my hack". Uses
 * {@code getEventDetails} (not the active-status-validated variant) on purpose so
 * transcripts stay viewable after an event ends — that's when gated exposure
 * promotes to public.
 */
@RestController
public class TranscriptViewController {

    private final TranscriptViewService transcriptViewService;
    private final EventService eventService;

    public TranscriptViewController(TranscriptViewService transcriptViewService,
                                    EventService eventService) {
        this.transcriptViewService = transcriptViewService;
        this.eventService = eventService;
    }

    /**
     * Gated drill-in for a leaderboard row. {@code claimId} identifies the row;
     * {@code sessionId} is the VIEWER's own session (from localStorage) used to
     * decide which levels they've earned the right to read. 404 when the event
     * doesn't expose transcripts or the row has none.
     */
    @GetMapping("/api/chatbot/transcript")
    public ResponseEntity<TranscriptView> transcript(
        HttpServletRequest request,
        @RequestParam String claimId,
        @RequestParam(required = false) String sessionId
    ) {
        String eventName = EventUtils.getEventName(request);
        EventDetails eventDetails = eventService.getEventDetails(eventName);
        TranscriptView view = transcriptViewService.gatedView(claimId, sessionId, eventName, eventDetails, Instant.now());
        return view == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(view);
    }

    /**
     * A player's own transcript, fully unlocked (it's theirs). Powers "replay my
     * hack". Not gated by event exposure. 404 when the session has no transcript.
     */
    @GetMapping("/api/chatbot/transcript/mine")
    public ResponseEntity<TranscriptView> mine(
        @RequestParam(required = false) String sessionId
    ) {
        TranscriptView view = transcriptViewService.ownView(sessionId);
        return view == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(view);
    }
}
