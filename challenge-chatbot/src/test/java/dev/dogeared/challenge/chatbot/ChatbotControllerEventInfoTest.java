package dev.dogeared.challenge.chatbot;

import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EventService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatbotControllerEventInfoTest {

    @Mock
    private ChatbotService chatbotService;

    @Mock
    private EventService eventService;

    @Mock
    private HttpServletRequest request;

    private ChatbotController controller;

    private static final String EVENT = "wc-dry-run";

    @BeforeEach
    void setUp() {
        controller = new ChatbotController(chatbotService, eventService);
    }

    private EventDetails sampleEvent() {
        EventDetails ev = new EventDetails();
        ev.setStartDate(Instant.parse("2026-01-01T00:00:00Z"));
        ev.setEndDate(Instant.parse("2026-12-31T23:59:59Z"));
        ev.setTimezone("UTC");
        return ev;
    }

    @Test
    void eventInfo_returns_formatted_dates_and_omits_absent_links() {
        EventDetails ev = sampleEvent();
        // termsAndConditionsUrl and supportUrl left null
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            ResponseEntity<EventInfoResponse> resp = controller.eventInfo(request);

            EventInfoResponse body = resp.getBody();
            assertNotNull(body, "body must not be null");
            assertNotNull(body.startDate(), "startDate must be present");
            assertNotNull(body.endDate(), "endDate must be present");
            // Optional fields stay null so the UI can branch on presence and the
            // @JsonInclude(NON_NULL) on the record omits them from the wire body.
            assertNull(body.termsAndConditionsUrl());
            assertNull(body.supportUrl());
        }
    }

    @Test
    void eventInfo_includes_terms_and_support_when_present() {
        EventDetails ev = sampleEvent();
        ev.setTermsAndConditionsUrl("https://example.com/terms");
        ev.setSupportUrl("https://example.com/support");
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            ResponseEntity<EventInfoResponse> resp = controller.eventInfo(request);

            EventInfoResponse body = resp.getBody();
            assertNotNull(body);
            assertEquals("https://example.com/terms", body.termsAndConditionsUrl());
            assertEquals("https://example.com/support", body.supportUrl());
        }
    }

    @Test
    void eventInfo_computes_prizesAvailable_as_max_minus_claimed() {
        EventDetails ev = sampleEvent();
        ev.setMaxPrizes(100);
        ev.setClaimedPrizes(37);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            EventInfoResponse body = controller.eventInfo(request).getBody();
            assertNotNull(body);
            assertEquals(63, body.prizesAvailable());
        }
    }

    @Test
    void eventInfo_treats_null_claimedPrizes_as_zero() {
        // Brand-new event with no claims yet — claimedPrizes hasn't been
        // initialized in Redis. We treat it as 0 so the panel shows the full
        // headroom rather than going null/hidden.
        EventDetails ev = sampleEvent();
        ev.setMaxPrizes(50);
        ev.setClaimedPrizes(null);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            EventInfoResponse body = controller.eventInfo(request).getBody();
            assertNotNull(body);
            assertEquals(50, body.prizesAvailable());
        }
    }

    @Test
    void eventInfo_omits_prizesAvailable_when_maxPrizes_unset() {
        // An event with no prize cap has no meaningful "available" count.
        // The field stays null so @JsonInclude(NON_NULL) strips it from the
        // wire body and the UI hides the row entirely.
        EventDetails ev = sampleEvent();
        ev.setMaxPrizes(null);
        ev.setClaimedPrizes(0);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            EventInfoResponse body = controller.eventInfo(request).getBody();
            assertNotNull(body);
            assertNull(body.prizesAvailable());
        }
    }

    @Test
    void eventInfo_floors_prizesAvailable_at_zero_if_overclaimed() {
        // Defensive: if claimedPrizes ever exceeds maxPrizes due to a
        // bookkeeping bug upstream, we'd rather show 0 than a negative
        // count in the page header.
        EventDetails ev = sampleEvent();
        ev.setMaxPrizes(10);
        ev.setClaimedPrizes(15);
        when(eventService.getEventDetails(EVENT)).thenReturn(ev);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            EventInfoResponse body = controller.eventInfo(request).getBody();
            assertNotNull(body);
            assertEquals(0, body.prizesAvailable());
        }
    }

    @Test
    void eventInfo_propagates_event_lookup_failure() {
        // Mirrors EventService's contract: if no event is configured for this
        // host, it throws. The controller doesn't swallow it — the global
        // exception handler returns an error response, and the UI hides the
        // event-info panel on fetch failure. We assert the throw bubbles up.
        when(eventService.getEventDetails(EVENT))
            .thenThrow(new dev.dogeared.exception.InvalidEventException("no event"));

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            org.junit.jupiter.api.Assertions.assertThrows(
                dev.dogeared.exception.InvalidEventException.class,
                () -> controller.eventInfo(request)
            );
        }
    }
}
