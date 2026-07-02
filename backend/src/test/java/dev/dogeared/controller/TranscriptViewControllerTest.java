package dev.dogeared.controller;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.TranscriptLevelSegment;
import dev.dogeared.model.TranscriptView;
import dev.dogeared.service.EventService;
import dev.dogeared.service.TranscriptViewService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TranscriptViewControllerTest {

    private final TranscriptViewService viewService = mock(TranscriptViewService.class);
    private final EventService eventService = mock(EventService.class);
    private final TranscriptViewController controller =
        new TranscriptViewController(viewService, eventService);

    private HttpServletRequest request() {
        HttpServletRequest r = mock(HttpServletRequest.class);
        when(r.getServerName()).thenReturn("test-event.example.com");
        return r;
    }

    private TranscriptView sampleView() {
        return new TranscriptView("azure-sly-cipher", 2, 2, "FINAL_WIN", "GATED", false,
            List.of(new TranscriptLevelSegment(1, true, 1, List.of())));
    }

    @Test
    void transcript_returns_200_with_view_when_viewable() {
        EventDetails ev = new EventDetails();
        when(eventService.getEventDetails("test-event")).thenReturn(ev);
        when(viewService.gatedView(eq("claim-1"), eq("viewer"), eq("test-event"), eq(ev), any(Instant.class)))
            .thenReturn(sampleView());

        ResponseEntity<TranscriptView> resp = controller.transcript(request(), "claim-1", "viewer");

        assertEquals(200, resp.getStatusCode().value());
        assertNotNull(resp.getBody());
        assertEquals("azure-sly-cipher", resp.getBody().alias());
    }

    @Test
    void transcript_returns_404_when_not_viewable() {
        when(eventService.getEventDetails("test-event")).thenReturn(new EventDetails());
        when(viewService.gatedView(any(), any(), any(), any(), any())).thenReturn(null);

        assertEquals(404, controller.transcript(request(), "claim-x", null).getStatusCode().value());
    }

    @Test
    void mine_returns_200_when_present_and_404_when_absent() {
        when(viewService.ownView("me")).thenReturn(sampleView());
        assertEquals(200, controller.mine("me").getStatusCode().value());

        when(viewService.ownView("nobody")).thenReturn(null);
        assertEquals(404, controller.mine("nobody").getStatusCode().value());
    }
}
