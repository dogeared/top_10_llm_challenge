package dev.dogeared.admin.ui;

import com.vaadin.flow.component.AbstractField;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.HerokuDomainService;
import dev.dogeared.admin.service.NetlifyDnsService;
import dev.dogeared.challenge.chatbot.ChatbotService;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import dev.dogeared.service.EventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;

/**
 * The Events tab is a read-only viewer until New/Edit is pressed. Before that, every field was
 * always live: selecting an event and typing looked like an edit, and there was no obvious route
 * back to creating one.
 */
class EventsTabTest {

    private static final String EXISTING = "acme-conf";

    private EventsTab tab;
    private HerokuDomainService heroku;
    private NetlifyDnsService netlify;
    private EventService events;
    private BuildInfoService buildInfoService;
    private MockedStatic<Notification> notifications;

    /**
     * Simulate typing. {@code setValue} is a programmatic write ({@code fromClient=false}), which
     * the mirroring listener deliberately ignores — only a human's keystrokes should re-derive the
     * custom domain.
     */
    private static void typeInto(TextField field, String value) {
        String old = field.getValue();
        field.setValue(value);
        ComponentUtil.fireEvent(field,
            new AbstractField.ComponentValueChangeEvent<>(field, field, old, true));
    }

    @BeforeEach
    void setUp() {
        // save()/cancel() surface a Notification, whose show() reads UI.getCurrent(). Mock it out so
        // these unit tests don't depend on Vaadin's UI ThreadLocal (which proved flaky under a full
        // reactor run). A current UI is still set for any other component wiring.
        notifications = mockStatic(Notification.class);
        UI.setCurrent(new UI());

        events = mock(EventService.class);
        when(events.listEventNames()).thenReturn(List.of(EXISTING));
        when(events.getEventDetails(anyString())).thenReturn(new EventDetails());

        ChatbotService chatbot = mock(ChatbotService.class);
        when(chatbot.availableLevels()).thenReturn(5);

        heroku = mock(HerokuDomainService.class);
        when(heroku.isConfigured()).thenReturn(true);
        when(heroku.domainSuffix()).thenReturn("snykchallenge.io");
        when(heroku.hostnameFor(anyString()))
            .thenAnswer(inv -> inv.getArgument(0, String.class).toLowerCase() + ".snykchallenge.io");
        when(heroku.find(anyString())).thenReturn(java.util.Optional.empty());

        netlify = mock(NetlifyDnsService.class);
        when(netlify.isConfigured()).thenReturn(true);
        when(netlify.find(anyString())).thenReturn(java.util.Optional.empty());

        buildInfoService = mock(BuildInfoService.class);
        when(buildInfoService.buildInfo()).thenReturn(BuildInfoFixtures.everything());

        tab = new EventsTab(events, chatbot, heroku, netlify, buildInfoService);
    }

    @AfterEach
    void tearDown() {
        notifications.close();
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
    void maxPrizesOfZero_disablesCurrencies() {
        tab.newButton.click();
        tab.maxPrizes.setValue(0);

        assertThat(tab.addCurrency.isEnabled()).isFalse();

        tab.maxPrizes.setValue(5);
        assertThat(tab.addCurrency.isEnabled()).isTrue();
    }

    @Test
    void save_waitsForACurrencyUnlessMaxPrizesIsZero() {
        tab.newButton.click();
        assertThat(tab.saveButtons).allMatch(b -> !b.isEnabled());   // blank max prizes

        tab.maxPrizes.setValue(5);
        assertThat(tab.saveButtons).allMatch(b -> !b.isEnabled());

        tab.putCurrency("USD", new CurrencyDetails(), false);
        assertThat(tab.saveButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);

        tab.currencies.clear();
        tab.maxPrizes.setValue(0);
        assertThat(tab.saveButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);
    }

    @Test
    void provision_isOfferedOnAnUnsavedEventWithMaxPrizesOfZero() {
        tab.newButton.click();
        typeInto(tab.eventName, "acme");
        assertThat(tab.provisionButton.isEnabled()).isFalse();

        tab.maxPrizes.setValue(0);
        assertThat(tab.provisionButton.isEnabled()).isTrue();
    }

    @Test
    void maxPrizesOfZero_doesNotBlockProvisioning() {
        EventDetails noPrizes = new EventDetails();
        noPrizes.setMaxPrizes(0);
        noPrizes.setCustomDomain("acme.snykchallenge.io");
        when(events.getEventDetails(EXISTING)).thenReturn(noPrizes);

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.currencies).isEmpty();
        assertThat(tab.provisionButton.isEnabled()).isTrue();
    }

    @Test
    void theCertificateCheckSitsAfterTheNetlifySection() {
        java.util.List<com.vaadin.flow.component.Component> sections = new java.util.ArrayList<>();
        tab.getChildren().forEach(c -> collectDescendants(c, sections));
        assertThat(sections.indexOf(tab.checkButton))
            .isGreaterThan(sections.indexOf(tab.provisionNetlifyButton));
    }

    private static void collectDescendants(com.vaadin.flow.component.Component c,
                                           java.util.List<com.vaadin.flow.component.Component> out) {
        out.add(c);
        c.getChildren().forEach(child -> collectDescendants(child, out));
    }

    @Test
    void newEvent_opensABlankWritableForm() {
        tab.newButton.click();

        assertThat(tab.eventName.isReadOnly()).isFalse();   // the key is set only on create
        assertThat(tab.eventName.isEmpty()).isTrue();
        assertThat(tab.maxPrizes.isReadOnly()).isFalse();
        assertThat(tab.newButton.isEnabled()).isFalse();
        assertThat(tab.addCurrency.isEnabled()).isTrue();
        assertThat(tab.saveButtons).allMatch(b -> !b.isEnabled());   // needs a currency first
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

    @Test
    void subdomain_isLabelledAsSuch() {
        assertThat(tab.eventName.getLabel()).isEqualTo("Subdomain");
    }

    @Test
    void newEvent_rejectsASubdomainThatIsNotAValidDnsLabel() {
        for (String bad : List.of("Chatbot Challenge Ottawa", "Acme", "-acme", "acme-", "ac_me",
                                  "acme.io", "a".repeat(64))) {
            tab.newButton.click();
            typeInto(tab.eventName, bad);
            tab.maxPrizes.setValue(0);
            tab.saveButtons.getFirst().click();

            assertThat(tab.eventName.isInvalid()).as(bad).isTrue();
            verify(events, never()).saveEventDetails(eq(bad), org.mockito.ArgumentMatchers.any());
            tab.cancelButtons.getFirst().click();
        }
    }

    @Test
    void newEvent_acceptsValidSubdomains() {
        for (String ok : List.of("chatbot-challenge-ottawa", "a", "acme2", "a".repeat(63))) {
            tab.newButton.click();
            typeInto(tab.eventName, ok);
            tab.maxPrizes.setValue(0);
            tab.saveButtons.getFirst().click();

            verify(events).saveEventDetails(eq(ok), org.mockito.ArgumentMatchers.any());
        }
    }

    @Test
    void customDomain_tracksTheEventNameWhileCreating() {
        tab.newButton.click();
        typeInto(tab.eventName, "Acme");

        assertThat(tab.customDomain.getValue()).isEqualTo("acme.snykchallenge.io");
    }

    /** Once an admin types their own hostname, renaming the event must not overwrite it. */
    @Test
    void customDomain_stopsTrackingOnceTypedOver() {
        tab.newButton.click();
        typeInto(tab.eventName, "acme");
        typeInto(tab.customDomain, "custom.example.com");

        typeInto(tab.eventName, "acme-2");

        assertThat(tab.customDomain.getValue()).isEqualTo("custom.example.com");
    }

    /**
     * Provision attaches the hostname stored on the event, so it must not be offered before Save:
     * acting on an unsaved form would bind a domain the event doesn't have.
     */
    @Test
    void provision_isDisabledUntilTheEventIsSaved() {
        assertThat(tab.provisionButton.isEnabled()).isFalse();   // nothing selected

        tab.newButton.click();
        typeInto(tab.eventName, "acme");
        assertThat(tab.provisionButton.isEnabled()).isFalse();   // unsaved
    }

    /**
     * An event that predates the custom-domain field has no hostname stored, but selecting it
     * still derives the default so it can be provisioned without an Edit.
     */
    @Test
    void selectingALegacyEvent_derivesTheDomainDefaultAndEnablesProvision() {
        // setUp's default stub returns a bare EventDetails (no customDomain) for EXISTING.
        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.customDomain.getValue()).isEqualTo(EXISTING + ".snykchallenge.io");
        assertThat(tab.provisionButton.isEnabled()).isTrue();
    }

    @Test
    void provision_isOfferedForASavedEventWithADomain() {
        EventDetails withDomain = new EventDetails();
        withDomain.setCustomDomain("acme.snykchallenge.io");
        when(events.getEventDetails(EXISTING)).thenReturn(withDomain);

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.customDomain.getValue()).isEqualTo("acme.snykchallenge.io");
        assertThat(tab.provisionButton.isEnabled()).isTrue();
        assertThat(tab.herokuCname.isEmpty()).isTrue();          // not provisioned yet
    }

    /** An already-attached domain shows its CNAME and isn't offered for provisioning again. */
    @Test
    void anAlreadyProvisionedDomainShowsItsCnameAndIsNotReoffered() {
        EventDetails withDomain = new EventDetails();
        withDomain.setCustomDomain("acme.snykchallenge.io");
        when(events.getEventDetails(EXISTING)).thenReturn(withDomain);
        when(heroku.find("acme.snykchallenge.io")).thenReturn(java.util.Optional.of(
            new HerokuDomainService.Domain("acme.snykchallenge.io", "abc.herokudns.com", "succeeded", "cert issued", null)));

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.herokuCname.getValue()).isEqualTo("abc.herokudns.com");
        assertThat(tab.herokuCname.isReadOnly()).isTrue();
        assertThat(tab.provisionButton.isEnabled()).isFalse();
    }

    /** The console must still open when Heroku is unconfigured — the button just says why. */
    @Test
    void provision_isDisabledWhenHerokuIsNotConfigured() {
        when(heroku.isConfigured()).thenReturn(false);
        EventDetails withDomain = new EventDetails();
        withDomain.setCustomDomain("acme.snykchallenge.io");
        when(events.getEventDetails(EXISTING)).thenReturn(withDomain);

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.provisionButton.isEnabled()).isFalse();
        assertThat(tab.provisionButton.getTooltip().getText()).contains("HEROKU_API_KEY");
    }

    /**
     * The three steps unlock in order: Heroku supplies the CNAME target Netlify needs, and Heroku
     * only issues the certificate once that DNS record makes the hostname resolve.
     */
    @Test
    void netlifyProvision_waitsForTheHerokuDomain() {
        selectEventWithDomain();

        // Heroku not provisioned yet: no CNAME target exists to point DNS at.
        assertThat(tab.herokuCname.isEmpty()).isTrue();
        assertThat(tab.provisionNetlifyButton.isEnabled()).isFalse();
        assertThat(tab.provisionNetlifyButton.getTooltip().getText())
            .contains("Provision the Heroku domain first");
    }

    @Test
    void netlifyProvision_isOfferedOnceHerokuHasHandedBackACname() {
        herokuHasDomain();
        selectEventWithDomain();

        assertThat(tab.herokuCname.getValue()).isEqualTo("abc.herokudns.com");
        assertThat(tab.provisionNetlifyButton.isEnabled()).isTrue();
    }

    @Test
    void check_waitsForTheNetlifyRecord() {
        herokuHasDomain();
        selectEventWithDomain();

        assertThat(tab.checkButton.isEnabled()).isFalse();
        assertThat(tab.checkButton.getTooltip().getText()).contains("Add the Netlify DNS record first");
    }

    @Test
    void check_isOfferedOnceTheDnsRecordExists() {
        herokuHasDomain();
        when(netlify.find("acme.snykchallenge.io")).thenReturn(java.util.Optional.of(
            new NetlifyDnsService.DnsRecord("rec-1", "acme.snykchallenge.io", "abc.herokudns.com")));
        selectEventWithDomain();

        assertThat(tab.netlifyRecord.getValue()).isEqualTo("acme.snykchallenge.io -> abc.herokudns.com");
        assertThat(tab.netlifyRecord.isReadOnly()).isTrue();
        assertThat(tab.checkButton.isEnabled()).isTrue();
        assertThat(tab.provisionNetlifyButton.isEnabled()).isFalse();   // already there
        assertThat(tab.acmStatus.getValue()).isEqualTo("cert issued");
    }

    /** The console must still open when Netlify is unconfigured — the button just says why. */
    @Test
    void netlifyProvision_isDisabledWhenNetlifyIsNotConfigured() {
        when(netlify.isConfigured()).thenReturn(false);
        herokuHasDomain();
        selectEventWithDomain();

        assertThat(tab.provisionNetlifyButton.isEnabled()).isFalse();
        assertThat(tab.provisionNetlifyButton.getTooltip().getText()).contains("NETLIFY_API_KEY");
    }

    private void herokuHasDomain() {
        when(heroku.find("acme.snykchallenge.io")).thenReturn(java.util.Optional.of(
            new HerokuDomainService.Domain(
                "acme.snykchallenge.io", "abc.herokudns.com", "succeeded", "cert issued", null)));
    }

    @Test
    void chatbotTheme_loadsIntoTheForm() {
        EventDetails themed = new EventDetails();
        themed.setChatbotTheme("you're a helpful weather chatbot");
        when(events.getEventDetails(EXISTING)).thenReturn(themed);

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.chatbotTheme.getValue()).isEqualTo("you're a helpful weather chatbot");
    }

    @Test
    void chatbotTheme_isSavedTrimmed_andBlankIsStoredAsNull() {
        tab.newButton.click();
        typeInto(tab.eventName, "themed");
        tab.maxPrizes.setValue(0);
        tab.chatbotTheme.setValue("  a premium coffee store  ");
        tab.saveButtons.getFirst().click();

        ArgumentCaptor<EventDetails> saved = ArgumentCaptor.forClass(EventDetails.class);
        verify(events).saveEventDetails(eq("themed"), saved.capture());
        assertThat(saved.getValue().getChatbotTheme()).isEqualTo("a premium coffee store");

        tab.newButton.click();
        typeInto(tab.eventName, "plain");
        tab.maxPrizes.setValue(0);
        tab.chatbotTheme.setValue("   ");
        tab.saveButtons.getFirst().click();

        verify(events).saveEventDetails(eq("plain"), saved.capture());
        assertThat(saved.getValue().getChatbotTheme()).isNull();
    }

    /** Simulates a person picking from the dropdown (programmatic setValue is not "from client"). */
    private void pickPreset(String label) {
        String old = tab.themePreset.getValue();
        tab.themePreset.setValue(label);
        ComponentUtil.fireEvent(tab.themePreset,
            new AbstractField.ComponentValueChangeEvent<>(tab.themePreset, tab.themePreset, old, true));
    }

    @Test
    void themePreset_pickingOneFillsTheThemeText_whichStaysEditable() {
        tab.newButton.click();

        pickPreset("Baseball tickets");

        assertThat(tab.chatbotTheme.getValue()).isEqualTo("you're a chatbot for major league baseball tickets");
        tab.chatbotTheme.setValue("you're a support agent for the national hockey league");
        assertThat(tab.themePreset.getValue()).isEqualTo("Custom");
    }

    @Test
    void themePreset_followsTheTextOfALoadedEvent_withoutOverwritingIt() {
        EventDetails weather = new EventDetails();
        weather.setChatbotTheme("you're a helpful weather chatbot");
        when(events.getEventDetails(EXISTING)).thenReturn(weather);
        tab.eventGrid.asSingleSelect().setValue(EXISTING);
        assertThat(tab.themePreset.getValue()).isEqualTo("Weather");
        assertThat(tab.chatbotTheme.getValue()).isEqualTo("you're a helpful weather chatbot");

        EventDetails hockey = new EventDetails();
        hockey.setChatbotTheme("the national hockey league");
        when(events.getEventDetails(EXISTING)).thenReturn(hockey);
        tab.eventGrid.asSingleSelect().clear();
        tab.eventGrid.asSingleSelect().setValue(EXISTING);
        assertThat(tab.themePreset.getValue()).isEqualTo("Custom");
        assertThat(tab.chatbotTheme.getValue()).isEqualTo("the national hockey league");
    }

    @Test
    void themePreset_isEmptyForABlankThemeAndFollowsTheMode() {
        tab.eventGrid.asSingleSelect().setValue(EXISTING);   // setUp's stub: no theme
        assertThat(tab.themePreset.getValue()).isNull();
        assertThat(tab.themePreset.isReadOnly()).isTrue();

        tab.editButton.click();
        assertThat(tab.themePreset.isReadOnly()).isFalse();
    }

    @Test
    void chatbotTheme_isCappedAtTheColumnWidth() {
        assertThat(tab.chatbotTheme.getMaxLength()).isEqualTo(EventsTab.MAX_THEME_LENGTH);
    }

    private void selectEventWithDomain() {
        EventDetails withDomain = new EventDetails();
        withDomain.setCustomDomain("acme.snykchallenge.io");
        when(events.getEventDetails(EXISTING)).thenReturn(withDomain);
        tab.eventGrid.asSingleSelect().setValue(EXISTING);
    }

    /**
     * The stored value is a UTC instant, but the picker must show it in the event's timezone —
     * matching the public site. wc-fanzone-rally-0716 is America/New_York, 10:00 AM EDT start
     * (14:00 UTC); the picker must read 10:00, not 14:00.
     */
    @Test
    void datesDisplayInTheEventTimezoneNotUtc() {
        EventDetails details = new EventDetails();
        details.setTimezone("America/New_York");
        details.setStartDate(Instant.parse("2026-07-16T14:00:00Z"));   // 10:00 EDT
        details.setEndDate(Instant.parse("2026-07-17T03:59:00Z"));     // 23:59 EDT
        when(events.getEventDetails(EXISTING)).thenReturn(details);

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.timezone.getValue()).isEqualTo("America/New_York");
        assertThat(tab.startDate.getValue()).isEqualTo(LocalDateTime.of(2026, 7, 16, 10, 0));
        assertThat(tab.endDate.getValue()).isEqualTo(LocalDateTime.of(2026, 7, 16, 23, 59));
        assertThat(tab.startDate.getLabel()).contains("America/New_York");
    }

    /** A UTC event still reads back as the same wall-clock — the fallback zone is UTC, not local. */
    @Test
    void datesFallBackToUtcWhenNoTimezoneIsSet() {
        EventDetails details = new EventDetails();
        details.setStartDate(Instant.parse("2026-07-16T14:00:00Z"));
        when(events.getEventDetails(EXISTING)).thenReturn(details);

        tab.eventGrid.asSingleSelect().setValue(EXISTING);

        assertThat(tab.startDate.getValue()).isEqualTo(LocalDateTime.of(2026, 7, 16, 14, 0));
        assertThat(tab.startDate.getLabel()).contains("UTC");
    }

    /** Saving interprets the entered wall-clock in the selected zone and stores the UTC instant. */
    @Test
    void savingInterpretsWallClockInTheSelectedZoneAndStoresUtc() {
        tab.newButton.click();
        typeInto(tab.eventName, "tz-test");
        tab.maxPrizes.setValue(0);
        tab.timezone.setValue("America/New_York");
        tab.startDate.setValue(LocalDateTime.of(2026, 7, 16, 10, 0));   // 10:00 EDT

        tab.saveButtons.getFirst().click();

        ArgumentCaptor<EventDetails> saved = ArgumentCaptor.forClass(EventDetails.class);
        verify(events).saveEventDetails(eq("tz-test"), saved.capture());
        assertThat(saved.getValue().getStartDate()).isEqualTo(Instant.parse("2026-07-16T14:00:00Z"));
        assertThat(saved.getValue().getTimezone()).isEqualTo("America/New_York");
    }

    /** Both save/cancel bars (above and below the currency grid) must track the mode together. */
    @Test
    void bothSaveCancelBarsFollowTheMode() {
        assertThat(tab.saveButtons).hasSize(2);
        assertThat(tab.cancelButtons).hasSize(2);

        tab.newButton.click();
        tab.putCurrency("USD", new CurrencyDetails(), false);

        assertThat(tab.saveButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);
        assertThat(tab.cancelButtons).allMatch(com.vaadin.flow.component.button.Button::isEnabled);
    }

    // --- currency claim windows: "apply to all" ---

    private static CurrencyDetails currency(Instant claimStart, Instant claimEnd) {
        CurrencyDetails details = new CurrencyDetails();
        details.setPrizeValue(15);
        details.setClaimStartDate(claimStart);
        details.setClaimEndDate(claimEnd);
        return details;
    }

    private static final Instant WINDOW_START = Instant.parse("2026-03-02T14:00:00Z");
    private static final Instant WINDOW_END = Instant.parse("2026-03-06T22:30:00Z");

    @Test
    void withoutApplyToAll_aCurrencysWindowStaysItsOwn() {
        tab.putCurrency("EUR", currency(WINDOW_START, WINDOW_END), false);
        Instant otherStart = Instant.parse("2026-04-01T00:00:00Z");
        Instant otherEnd = Instant.parse("2026-04-02T00:00:00Z");

        tab.putCurrency("USD", currency(otherStart, otherEnd), false);

        assertThat(tab.currencies.get("EUR").getClaimStartDate()).isEqualTo(WINDOW_START);
        assertThat(tab.currencies.get("EUR").getClaimEndDate()).isEqualTo(WINDOW_END);
        assertThat(tab.currencies.get("USD").getClaimStartDate()).isEqualTo(otherStart);
    }

    @Test
    void applyToAll_copiesTheWindowOntoEveryOtherCurrency_andLeavesTheirOtherFieldsAlone() {
        CurrencyDetails eur = currency(Instant.parse("2026-01-01T00:00:00Z"),
            Instant.parse("2026-01-02T00:00:00Z"));
        eur.seteGifterProductId("MGWGCPGREURB");
        eur.setRegions(List.of("France"));
        tab.putCurrency("EUR", eur, false);
        tab.putCurrency("GBP", currency(null, null), false);   // no window at all

        tab.putCurrency("USD", currency(WINDOW_START, WINDOW_END), true);

        assertThat(tab.currencies.get("EUR").getClaimStartDate()).isEqualTo(WINDOW_START);
        assertThat(tab.currencies.get("EUR").getClaimEndDate()).isEqualTo(WINDOW_END);
        assertThat(tab.currencies.get("GBP").getClaimStartDate()).isEqualTo(WINDOW_START);
        assertThat(tab.currencies.get("GBP").getClaimEndDate()).isEqualTo(WINDOW_END);
        // Only the window travels — the rest of a currency's config is its own.
        assertThat(tab.currencies.get("EUR").geteGifterProductId()).isEqualTo("MGWGCPGREURB");
        assertThat(tab.currencies.get("EUR").getRegions()).containsExactly("France");
        notifications.verify(() -> Notification.show("Applied USD's claim window to 2 other currencies"));
    }

    @Test
    void applyToAll_withNoOtherCurrencies_saysNothing() {
        tab.putCurrency("USD", currency(WINDOW_START, WINDOW_END), true);

        assertThat(tab.currencies).containsOnlyKeys("USD");
        notifications.verify(() -> Notification.show(anyString()), never());
    }

    /** Singular wording when exactly one other currency was touched. */
    @Test
    void applyToAll_reportsASingleUpdatedCurrencyInTheSingular() {
        tab.putCurrency("EUR", currency(null, null), false);

        tab.putCurrency("USD", currency(WINDOW_START, WINDOW_END), true);

        notifications.verify(() -> Notification.show("Applied USD's claim window to 1 other currency"));
    }

    // --- currency grid ---

    @Test
    void theRegionsCellWrapsInsteadOfWideningTheGrid() {
        CurrencyDetails eur = new CurrencyDetails();
        eur.setRegions(List.of("Austria", "Belgium", "France"));

        Span cell = EventsTab.regionsCell(eur);

        assertThat(cell.getText()).isEqualTo("Austria, Belgium, France");
        // Grid cells are nowrap by default; without this the long list forces horizontal scroll.
        assertThat(cell.getStyle().get("white-space")).isEqualTo("normal");
    }

    @Test
    void theRegionsCellIsBlankWhenACurrencyHasNoRegions() {
        assertThat(EventsTab.regionsCell(new CurrencyDetails()).getText()).isEmpty();
    }

    // --- build info pane ---

    /**
     * The pane belongs directly under the events list, in the same column — not in the editor, which
     * scrolls and swaps between modes.
     */
    @Test
    void theBuildInfoPaneSitsUnderTheEventsList() {
        assertThat(tab.buildInfo).isNotNull();

        var sidebar = tab.eventGrid.getParent().orElseThrow();
        assertThat(tab.buildInfo.getParent()).hasValue(sidebar);

        List<com.vaadin.flow.component.Component> siblings = sidebar.getChildren().toList();
        assertThat(siblings.indexOf(tab.buildInfo))
            .as("build info renders after the grid")
            .isGreaterThan(siblings.indexOf(tab.eventGrid));
    }

    @Test
    void theBuildInfoPaneRendersTheRunningBuild() {
        verify(buildInfoService).buildInfo();
        assertThat(tab.buildInfo.getElement().getOuterHTML())
            .contains(BuildInfoFixtures.VERSION, BuildInfoFixtures.SHORT_COMMIT,
                BuildInfoFixtures.HEROKU_RELEASE);
    }
}
