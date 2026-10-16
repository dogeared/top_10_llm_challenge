package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.dom.Element;
import dev.dogeared.model.PrizeFunnel;
import dev.dogeared.service.EventService;
import com.vaadin.flow.server.VaadinSession;
import dev.dogeared.service.PrizeFunnelService;
import org.mockito.Answers;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FunnelTabTest {

    @Test
    void summarize_showsStepConversion() {
        PrizeFunnel f = new PrizeFunnel("evt", 10, 5, 4, List.of());

        assertThat(FunnelTab.summarize(f))
            .isEqualTo("Solved: 10  →  Proof submitted: 5 (50%)  →  Gift card ordered: 4 (80%)");
    }

    @Test
    void summarize_flagsMissingSolvedCountAndSkipsPercent() {
        PrizeFunnel f = new PrizeFunnel("evt", null, 5, 0, List.of());

        assertThat(FunnelTab.summarize(f))
            .isEqualTo("Solved: " + FunnelTab.SOLVED_UNAVAILABLE
                + "  →  Proof submitted: 5  →  Gift card ordered: 0 (0%)");
    }

    @Test
    void summarize_avoidsDivideByZero() {
        PrizeFunnel f = new PrizeFunnel("evt", 0, 0, 0, List.of());

        assertThat(FunnelTab.summarize(f)).doesNotContain("%");
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> T find(Component root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root.getElement(), type, found);
        return found.getFirst();
    }

    private static <T extends Component> void collect(Element element, Class<T> type, List<T> found) {
        element.getComponent().filter(type::isInstance).map(type::cast).ifPresent(found::add);
        element.getChildren().forEach(child -> collect(child, type, found));
    }

    @Test
    void downloadLink_isHiddenUntilAnEventIsPicked() {
        EventService events = mock(EventService.class);
        PrizeFunnelService funnels = mock(PrizeFunnelService.class);
        when(events.listEventNames()).thenReturn(List.of("telus"));
        when(funnels.funnelFor("telus")).thenReturn(new PrizeFunnel("telus", null, 0, 0, List.of()));
        // Registering the download endpoint needs a session; deep stubs satisfy the registry chain.
        VaadinSession session = mock(VaadinSession.class, Answers.RETURNS_DEEP_STUBS);
        UI ui = new UI();
        ui.getInternals().setSession(session);
        UI.setCurrent(ui);
        FunnelTab tab = new FunnelTab(events, funnels);
        ui.add(tab);
        tab.loadEvents();
        Anchor download = find(tab, Anchor.class);
        ComboBox<String> event = find(tab, ComboBox.class);

        assertThat(download.isVisible()).isFalse();

        event.setValue("telus");
        assertThat(download.isVisible()).isTrue();

        event.clear();
        assertThat(download.isVisible()).isFalse();
        UI.setCurrent(null);
    }
}
