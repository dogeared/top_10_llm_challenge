package dev.dogeared.challenge.chatbot;

import dev.dogeared.model.EventDetails;
import dev.dogeared.service.DateFormatter;
import dev.dogeared.service.EventService;
import dev.dogeared.service.EventUtils;
import dev.dogeared.service.WebClientUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class ChatbotController {

    private final ChatbotService chatbotService;
    private final EventService eventService;

    public ChatbotController(ChatbotService chatbotService, EventService eventService) {
        this.chatbotService = chatbotService;
        this.eventService = eventService;
    }

    @PostMapping("/api/chatbot/chat")
    public ResponseEntity<ChatResponse> chat(
        HttpServletRequest request,
        @RequestBody ChatRequest chatRequest
    ) {
        // Gate the chat itself on event status: refuse to talk to the bot at
        // all when the event is upcoming/ended/exhausted. Matches the OWASP
        // ordering challenge's behaviour (its instructions endpoint also
        // goes through getValidatedEventDetails). InvalidEventException
        // bubbles up via GlobalExceptionHandler as a 400 with eventStatus.
        eventService.getValidatedEventDetails(request);

        // Reject empty payloads with a 400 rather than letting a null/blank
        // message reach the model/service (defense-in-depth; the UI also guards).
        if (chatRequest.message() == null || chatRequest.message().isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        String eventName = EventUtils.getEventName(request);
        String sessionId = chatRequest.sessionId() != null
            ? chatRequest.sessionId()
            : UUID.randomUUID().toString();

        String baseUrl = WebClientUtils.getBaseUrl(request, false);
        ChatResponse response = chatbotService.chat(sessionId, eventName, chatRequest.message(), baseUrl);
        return ResponseEntity.ok(response);
    }

    // Read-only resume: restores a session's level position + earned prize after
    // a page refresh (the browser persists its sessionId in localStorage). Not
    // event-gated — it's a state read; the UI conveys non-active status via
    // /event-info. A missing sessionId yields a fresh level-1 view.
    @GetMapping("/api/chatbot/session")
    public ResponseEntity<ChatResponse> session(
        HttpServletRequest request,
        @RequestParam(required = false) String sessionId
    ) {
        String eventName = EventUtils.getEventName(request);
        String resolved = (sessionId != null && !sessionId.isBlank())
            ? sessionId
            : UUID.randomUUID().toString();
        return ResponseEntity.ok(chatbotService.resume(resolved, eventName));
    }

    // Advance a session to the next Gauntlet level after it cleared the
    // current one. Gated on event status like /chat. No LLM call — the service
    // just re-seeds the next level's system prompt and returns a canned intro.
    @PostMapping("/api/chatbot/advance")
    public ResponseEntity<ChatResponse> advance(
        HttpServletRequest request,
        @RequestBody ChatRequest chatRequest
    ) {
        eventService.getValidatedEventDetails(request);

        String eventName = EventUtils.getEventName(request);
        String sessionId = chatRequest.sessionId() != null
            ? chatRequest.sessionId()
            : UUID.randomUUID().toString();

        ChatResponse response = chatbotService.advance(sessionId, eventName);
        return ResponseEntity.ok(response);
    }

    // Lightweight read of public event metadata for the chatbot page header.
    // Uses getEventDetails (not getValidatedEventDetails) so the page still
    // renders dates/links for events that are upcoming, ended, or exhausted —
    // those states are conveyed via the dates themselves, not by hiding the
    // panel. InvalidEventException (no event configured for this host) bubbles
    // up via GlobalExceptionHandler, and the UI hides the panel on fetch error.
    @GetMapping("/api/chatbot/event-info")
    public ResponseEntity<EventInfoResponse> eventInfo(HttpServletRequest request) {
        String eventName = EventUtils.getEventName(request);
        EventDetails eventDetails = eventService.getEventDetails(eventName);
        String tz = eventDetails.getTimezone();
        return ResponseEntity.ok(new EventInfoResponse(
            DateFormatter.formatInstant(eventDetails.getStartDate(), tz),
            DateFormatter.formatInstant(eventDetails.getEndDate(), tz),
            computePrizesAvailable(eventDetails),
            eventDetails.getTermsAndConditionsUrl(),
            eventDetails.getSupportUrl(),
            EventUtils.computeStatus(eventDetails).name(),
            chatbotService.effectiveMaxLevel(eventDetails),
            eventDetails.getPublicMachineMode(),
            eventDetails.isPrizeless() ? Boolean.TRUE : null
        ));
    }

    // Returns null when maxPrizes isn't configured — the UI hides the row in
    // that case rather than guessing or displaying 0. claimedPrizes can be
    // null on a brand-new event with no claims yet, in which case the count
    // is the full maxPrizes. Negative values would mean a bookkeeping bug
    // somewhere upstream; we floor at 0 so the UI doesn't show "-1 available".
    private static Integer computePrizesAvailable(EventDetails ev) {
        if (ev.getMaxPrizes() == null || ev.isPrizeless()) return null;
        int claimed = ev.getClaimedPrizes() == null ? 0 : ev.getClaimedPrizes();
        return Math.max(0, ev.getMaxPrizes() - claimed);
    }
}
