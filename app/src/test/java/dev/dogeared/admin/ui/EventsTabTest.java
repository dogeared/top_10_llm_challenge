package dev.dogeared.admin.ui;

import com.vaadin.flow.component.UI;
import dev.dogeared.challenge.chatbot.ChatbotService;
import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The Events tab is a read-only viewer until New/Edit is pressed. Before that, every field was
 * always live: selecting an event and typing looked like an edit, and there was no obvious route
 * back to creating one.
 */
class EventsTabTest {

    private static final String EXISTING = "acme-conf";

    private EventsTab tab;

    @BeforeEach
    void setUp() {
        // cancel() surfaces a Notification, which needs a current UI to attach to.
        UI.setCurrent(new UI());

        EventService events = mock(EventService.class);
        when(events.listEventNames()).thenReturn(List.of(EXISTING));
        when(events.getEventDetails(anyString())).thenReturn(new EventDetails());

        ChatbotService chatbot = mock(ChatbotService.class);
        when(chatbot.availableLevels()).thenReturn(5);

        tab = new EventsTab(events, chatbot);
    }

    @AfterEach
    void tearDown() {
        UI.setCurrent(null);   // ThreadLocal: leaking it would bleed into other tests
    }

    @Test
    void startsReadOnlyWithNothingSelected() {
        assertThat(tab.eventName.isReadOnly()).isTrue();
        assertThat(tab.maxPrizes.isReadOnly()).isTrue();
        assertThat(tab.newButton.isEnabled()).isTrue();
        assertThat(tab.editButton.isVisible()).isFalse();
        assertThat(tab.deleteButton.isEnabled()).isFalse();
        assertThat(tab.addCurrency.isEnabled()).isFalse();
        assertThat(tab.saveButtons).allMatch(b -> !b.isEnabled());
        assertThat(tab.cancelButtons).allMatch(b -> !b.isEnabled());
    }

    @Test
    void newEvent_opensABlankWritableForm() {
        tab.newButton.click();

        assertThat(tab.eventName.isReadOnly()).isFalse();   // the key is set only on create
        assertThat(tab.eventName.isEmpty()).isTrue();
        assertThat(tab.maxPrizes.isReadOnly()).isFalse();
        assertThat(tab.newButton.isEnabled()).isFalse();
        assertThat(tab.addCurrency.isEnabled()).isTrue();
        assertThat(tab.saveButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);
        assertThat(tab.eventGrid.isEnabled()).isFalse();    // no silent discard mid-edit
    }

    @Test
    void selectingAnEvent_showsItReadOnlyAndOffersEdit() {
        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.eventName.getValue()).isEqualTo(EXISTING);
        assertThat(tab.eventName.isReadOnly()).isTrue();
        assertThat(tab.maxPrizes.isReadOnly()).isTrue();
        assertThat(tab.editButton.isVisible()).isTrue();
        assertThat(tab.editButton.isEnabled()).isTrue();
        assertThat(tab.deleteButton.isEnabled()).isTrue();
        assertThat(tab.newButton.isEnabled()).isTrue();
        assertThat(tab.addCurrency.isEnabled()).isFalse();
    }

    @Test
    void editEvent_unlocksTheFieldsButNotTheKey() {
        tab.eventGrid.asSingleSelect().setValue(EXISTING);
        tab.editButton.click();

        assertThat(tab.maxPrizes.isReadOnly()).isFalse();
        assertThat(tab.addCurrency.isEnabled()).isTrue();
        // Renaming would not rename the event — it would write a second copy under a new Redis key.
        assertThat(tab.eventName.isReadOnly()).isTrue();
        assertThat(tab.newButton.isEnabled()).isFalse();
        assertThat(tab.editButton.isEnabled()).isFalse();
        assertThat(tab.eventGrid.isEnabled()).isFalse();
    }

    @Test
    void cancel_revertsEditsAndReturnsToReadOnly() {
        tab.eventGrid.asSingleSelect().setValue(EXISTING);
        tab.editButton.click();
        tab.maxPrizes.setValue(999);

        tab.cancelButtons.getFirst().click();

        assertThat(tab.maxPrizes.isReadOnly()).isTrue();
        assertThat(tab.maxPrizes.getValue()).isNull();   // re-read from the store, edit discarded
        assertThat(tab.newButton.isEnabled()).isTrue();
        assertThat(tab.editButton.isEnabled()).isTrue();
        assertThat(tab.eventGrid.isEnabled()).isTrue();
    }

    @Test
    void cancel_afterNewEvent_returnsToTheEmptyReadOnlyState() {
        tab.newButton.click();
        tab.eventName.setValue("half-typed");

        tab.cancelButtons.getFirst().click();

        assertThat(tab.eventName.isReadOnly()).isTrue();
        assertThat(tab.eventName.isEmpty()).isTrue();
        assertThat(tab.editButton.isVisible()).isFalse();
        assertThat(tab.newButton.isEnabled()).isTrue();
        assertThat(tab.eventGrid.isEnabled()).isTrue();
    }

    /** Both save/cancel bars (above and below the currency grid) must track the mode together. */
    @Test
    void bothSaveCancelBarsFollowTheMode() {
        assertThat(tab.saveButtons).hasSize(2);
        assertThat(tab.cancelButtons).hasSize(2);

        tab.newButton.click();

        assertThat(tab.saveButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);
        assertThat(tab.cancelButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);
    }
}
