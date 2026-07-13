package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ValidationException;
import dev.dogeared.challenge.chatbot.ChatbotService;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import dev.dogeared.service.EventService;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Events tab. Section 1 (implemented): CRUD over the Redis-backed
 * {@link EventDetails}, reusing {@link EventService}. Sections 2 (Heroku DNS) and
 * 3 (Netlify DNS) are placeholders for a later pass.
 */
public class EventsTab extends VerticalLayout {

    private final EventService eventService;

    private final Grid<String> eventGrid = new Grid<>();
    private final Binder<EventDetails> binder = new Binder<>(EventDetails.class);

    /** Every IANA zone the JVM knows, sorted -- the timezone dropdown's items. */
    private static final List<String> ZONE_IDS = ZoneId.getAvailableZoneIds().stream().sorted().toList();

    private final TextField eventName = new TextField("Event name (Redis key)");
    private final IntegerField maxPrizes = new IntegerField("Max prizes");
    private final IntegerField claimedPrizes = new IntegerField("Claimed prizes");
    private final DateTimePicker startDate = new DateTimePicker("Start date (UTC)");
    private final DateTimePicker endDate = new DateTimePicker("End date (UTC)");
    private final DateTimePicker prizeClaimStartDate = new DateTimePicker("Prize claim start (UTC)");
    private final DateTimePicker prizeClaimEndDate = new DateTimePicker("Prize claim end (UTC)");
    private final ComboBox<String> timezone = new ComboBox<>("Timezone (IANA)");
    private final TextField termsUrl = new TextField("Terms & conditions URL");
    private final TextField supportUrl = new TextField("Support URL");
    private final Checkbox leaderboardQrCode = new Checkbox("Leaderboard QR code");
    private final IntegerField leaderboardRefresh = new IntegerField("Leaderboard refresh (s)");
    private final Checkbox publicMachineMode = new Checkbox("Public machine mode");
    private final IntegerField maxLevel = new IntegerField("Max chatbot level");
    private final Checkbox captureTranscripts = new Checkbox("Capture transcripts");
    private final Select<String> transcriptExposure = new Select<>();

    /** Highest ladder height the chatbot can actually run (count of level prompts on the classpath). */
    private final int availableLevels;

    // The prize-claim window mirrors the event window until an admin edits it by hand -- after
    // that it's theirs, and moving the event dates must not silently overwrite their choice.
    private boolean prizeClaimStartEdited;
    private boolean prizeClaimEndEdited;

    // Working copy of the event's currencies, edited via CurrencyDialog.
    private final Map<String, CurrencyDetails> currencies = new LinkedHashMap<>();
    private final Grid<Map.Entry<String, CurrencyDetails>> currencyGrid = new Grid<>();

    // Name of the event currently loaded in the form; null means "new/unsaved".
    private String editingKey;

    public EventsTab(EventService eventService, ChatbotService chatbotService) {
        this.eventService = eventService;
        this.availableLevels = chatbotService.availableLevels();
        setSizeFull();
        setPadding(true);

        configureEventGrid();
        configureTimezone();
        configureMaxLevel();
        configurePrizeClaimMirroring();
        configureBinder();

        VerticalLayout editor = buildEditor();
        HorizontalLayout body = new HorizontalLayout(eventGrid, editor);
        body.setSizeFull();
        body.setFlexGrow(0, eventGrid);
        body.setFlexGrow(1, editor);
        add(body);
        expand(body);

        refreshEventGrid();
        clearForm();
    }

    private void configureEventGrid() {
        eventGrid.addColumn(name -> name).setHeader("Events");
        eventGrid.setWidth("260px");
        eventGrid.asSingleSelect().addValueChangeListener(e -> {
            if (e.getValue() != null) {
                loadEvent(e.getValue());
            }
        });
    }

    private VerticalLayout buildEditor() {
        transcriptExposure.setLabel("Transcript exposure");
        transcriptExposure.setItems("none", "gated", "public");
        transcriptExposure.setEmptySelectionAllowed(true);

        FormLayout fields = new FormLayout(
            eventName, timezone,
            maxPrizes, claimedPrizes,
            startDate, endDate,
            prizeClaimStartDate, prizeClaimEndDate,
            termsUrl, supportUrl,
            leaderboardRefresh, maxLevel,
            leaderboardQrCode, publicMachineMode,
            captureTranscripts, transcriptExposure);

        Button newButton = new Button("New", e -> {
            eventGrid.asSingleSelect().clear();
            clearForm();
        });
        Button saveButton = new Button("Save", e -> save());
        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button deleteButton = new Button("Delete", e -> confirmDelete());
        deleteButton.addThemeVariants(ButtonVariant.LUMO_ERROR);
        HorizontalLayout actions = new HorizontalLayout(newButton, saveButton, deleteButton);

        VerticalLayout editor = new VerticalLayout(
            new H3("Event details"), fields, actions,
            buildCurrencySection(),
            // The currency grid pushes the top action bar off-screen on an event with several
            // currencies. Repeat save/cancel here so the edit can be committed from the bottom.
            buildFooterActions(),
            dnsPlaceholder("Heroku DNS", "Manage Heroku custom-domain DNS for this event."),
            dnsPlaceholder("Netlify DNS", "Manage Netlify DNS for this event."));
        editor.setPadding(false);
        editor.getStyle().set("overflow", "auto");
        return editor;
    }

    /** A second save/cancel, below the currency grid. Same actions as the top bar -- fresh Button
     *  instances because a Vaadin component can only live at one place in the tree. */
    private HorizontalLayout buildFooterActions() {
        Button save = new Button("Save", e -> save());
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> cancel());
        return new HorizontalLayout(save, cancel);
    }

    private VerticalLayout buildCurrencySection() {
        currencyGrid.addColumn(Map.Entry::getKey).setHeader("Currency").setAutoWidth(true);
        currencyGrid.addColumn(entry -> entry.getValue().getPrizeValue())
            .setHeader("Prize value (cents)").setAutoWidth(true);
        currencyGrid.addColumn(entry -> entry.getValue().geteGifterProductId())
            .setHeader("eGifter product ID").setAutoWidth(true);
        currencyGrid.addColumn(entry -> {
            List<String> r = entry.getValue().getRegions();
            return r == null ? "" : String.join(", ", r);
        }).setHeader("Regions").setAutoWidth(true);
        currencyGrid.addComponentColumn(entry -> {
            Button edit = new Button("Edit", e -> new CurrencyDialog(
                entry.getKey(), entry.getValue(), currencies.keySet(), this::putCurrency).open());
            edit.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
            Button remove = new Button("Remove", e -> {
                currencies.remove(entry.getKey());
                refreshCurrencyGrid();
            });
            remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);
            return new HorizontalLayout(edit, remove);
        }).setHeader("").setAutoWidth(true);
        currencyGrid.setAllRowsVisible(true);

        Button addCurrency = new Button("Add currency",
            e -> new CurrencyDialog(null, null, currencies.keySet(), this::putCurrency).open());

        VerticalLayout section = new VerticalLayout(new H3("Currencies"), addCurrency, currencyGrid);
        section.setPadding(false);
        return section;
    }

    private VerticalLayout dnsPlaceholder(String title, String description) {
        VerticalLayout panel = new VerticalLayout(new H3(title), new Paragraph(description + " (coming soon)"));
        panel.setPadding(true);
        panel.getStyle()
            .set("border", "1px dashed var(--lumo-contrast-30pct)")
            .set("border-radius", "var(--lumo-border-radius-m)")
            .set("opacity", "0.6");
        return panel;
    }

    private void configureTimezone() {
        timezone.setItems(ZONE_IDS);
        timezone.setPlaceholder("America/New_York");
        timezone.setClearButtonVisible(true);
        timezone.setHelperText("IANA zone ID");
    }

    private void configureMaxLevel() {
        maxLevel.setMin(1);
        maxLevel.setMax(availableLevels);
        maxLevel.setStepButtonsVisible(true);
        maxLevel.setHelperText("1–" + availableLevels + "; empty = all levels");
    }

    /**
     * Seed the prize-claim window from the event window. The claim window is almost always the
     * event window, and a value out of range here silently breaks claiming, so default it — but
     * only until the admin sets it themselves ({@code isFromClient}), never after.
     */
    private void configurePrizeClaimMirroring() {
        prizeClaimStartDate.addValueChangeListener(e -> {
            if (e.isFromClient()) {
                prizeClaimStartEdited = true;
            }
        });
        prizeClaimEndDate.addValueChangeListener(e -> {
            if (e.isFromClient()) {
                prizeClaimEndEdited = true;
            }
        });
        startDate.addValueChangeListener(e -> {
            if (e.isFromClient() && !prizeClaimStartEdited) {
                prizeClaimStartDate.setValue(e.getValue());
            }
        });
        endDate.addValueChangeListener(e -> {
            if (e.isFromClient() && !prizeClaimEndEdited) {
                prizeClaimEndDate.setValue(e.getValue());
            }
        });
    }

    private void configureBinder() {
        binder.forField(maxPrizes).bind(EventDetails::getMaxPrizes, EventDetails::setMaxPrizes);
        binder.forField(claimedPrizes).bind(EventDetails::getClaimedPrizes, EventDetails::setClaimedPrizes);
        binder.forField(startDate)
            .withConverter(EventsTab::toInstant, EventsTab::toLocalDateTime)
            .bind(EventDetails::getStartDate, EventDetails::setStartDate);
        binder.forField(endDate)
            .withConverter(EventsTab::toInstant, EventsTab::toLocalDateTime)
            .bind(EventDetails::getEndDate, EventDetails::setEndDate);
        binder.forField(prizeClaimStartDate)
            .withConverter(EventsTab::toInstant, EventsTab::toLocalDateTime)
            .bind(EventDetails::getPrizeClaimStartDate, EventDetails::setPrizeClaimStartDate);
        binder.forField(prizeClaimEndDate)
            .withConverter(EventsTab::toInstant, EventsTab::toLocalDateTime)
            .bind(EventDetails::getPrizeClaimEndDate, EventDetails::setPrizeClaimEndDate);
        binder.forField(timezone).bind(EventDetails::getTimezone, EventDetails::setTimezone);
        binder.forField(termsUrl).bind(EventDetails::getTermsAndConditionsUrl, EventDetails::setTermsAndConditionsUrl);
        binder.forField(supportUrl).bind(EventDetails::getSupportUrl, EventDetails::setSupportUrl);
        binder.forField(leaderboardQrCode).bind(EventDetails::getLeaderboardQrCode, EventDetails::setLeaderboardQrCode);
        binder.forField(leaderboardRefresh).bind(EventDetails::getLeaderboardRefresh, EventDetails::setLeaderboardRefresh);
        binder.forField(publicMachineMode).bind(EventDetails::getPublicMachineMode, EventDetails::setPublicMachineMode);
        // ChatbotService clamps out-of-range values instead of failing, so an unnoticed 9 would
        // just run as 5. Reject it here rather than saving something we won't honour.
        binder.forField(maxLevel)
            .withValidator(v -> v == null || (v >= 1 && v <= availableLevels),
                "Must be between 1 and " + availableLevels)
            .bind(EventDetails::getMaxLevel, EventDetails::setMaxLevel);
        binder.forField(captureTranscripts).bind(EventDetails::getCaptureTranscripts, EventDetails::setCaptureTranscripts);
        binder.forField(transcriptExposure).bind(EventDetails::getTranscriptExposure, EventDetails::setTranscriptExposure);
    }

    private void loadEvent(String name) {
        EventDetails details = eventService.getEventDetails(name);
        editingKey = name;
        eventName.setValue(name);
        ensureTimezoneSelectable(details.getTimezone());
        binder.readBean(details);
        // A claim window already on the event is the admin's, not ours to re-mirror. One that
        // isn't set yet still gets seeded when they pick the event dates.
        prizeClaimStartEdited = details.getPrizeClaimStartDate() != null;
        prizeClaimEndEdited = details.getPrizeClaimEndDate() != null;
        currencies.clear();
        if (details.getCurrencies() != null) {
            currencies.putAll(details.getCurrencies());
        }
        refreshCurrencyGrid();
    }

    /**
     * A saved event may carry a zone this JVM's tzdb doesn't list (a since-renamed zone, or one
     * hand-written into Redis). Keep it in the dropdown so opening the event doesn't quietly
     * blank the field and save the blank back.
     */
    private void ensureTimezoneSelectable(String stored) {
        if (stored == null || stored.isBlank() || ZONE_IDS.contains(stored)) {
            timezone.setItems(ZONE_IDS);
            return;
        }
        List<String> withStored = new ArrayList<>(ZONE_IDS);
        withStored.add(stored);
        timezone.setItems(withStored.stream().sorted().toList());
    }

    private void save() {
        String key = eventName.getValue();
        if (key == null || key.isBlank()) {
            Notification.show("Event name is required");
            return;
        }
        EventDetails details = new EventDetails();
        try {
            binder.writeBean(details);
        } catch (ValidationException ex) {
            Notification.show("Please fix invalid fields");
            return;
        }
        details.setCurrencies(currencies.isEmpty() ? null : new LinkedHashMap<>(currencies));
        eventService.saveEventDetails(key.trim(), details);
        editingKey = key.trim();
        refreshEventGrid();
        eventGrid.asSingleSelect().setValue(editingKey);
        Notification.show("Saved event " + editingKey);
    }

    /**
     * Discard uncommitted edits — including added/removed currencies, which live in a working map
     * until save. Reverts to the stored event, or clears the form if it was never saved.
     */
    private void cancel() {
        if (editingKey == null) {
            clearForm();
            Notification.show("Discarded changes");
            return;
        }
        loadEvent(editingKey);
        Notification.show("Discarded changes to " + editingKey);
    }

    private void confirmDelete() {
        if (editingKey == null) {
            Notification.show("Nothing to delete — this event hasn't been saved");
            return;
        }
        String target = editingKey;
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader("Delete event");
        dialog.setText("Delete event \"" + target + "\"? This cannot be undone.");
        dialog.setCancelable(true);
        dialog.setConfirmText("Delete");
        dialog.setConfirmButtonTheme("error primary");
        dialog.addConfirmListener(e -> {
            eventService.deleteEvent(target);
            eventGrid.asSingleSelect().clear();
            clearForm();
            refreshEventGrid();
            Notification.show("Deleted event " + target);
        });
        dialog.open();
    }

    private void clearForm() {
        editingKey = null;
        eventName.clear();
        ensureTimezoneSelectable(null);
        // A new event's claim window is unset, so it mirrors the event dates as they're picked.
        prizeClaimStartEdited = false;
        prizeClaimEndEdited = false;
        binder.readBean(new EventDetails());
        // After readBean: a new event has claimed nothing. (EventDetails can't carry this as a
        // field default -- see EventDetailsJacksonTest -- so the form owns it.)
        claimedPrizes.setValue(0);
        currencies.clear();
        refreshCurrencyGrid();
    }

    private void putCurrency(String code, CurrencyDetails details) {
        currencies.put(code, details);
        refreshCurrencyGrid();
    }

    private void refreshCurrencyGrid() {
        currencyGrid.setItems(currencies.entrySet());
    }

    private void refreshEventGrid() {
        eventGrid.setItems(eventService.listEventNames());
    }

    private static Instant toInstant(LocalDateTime ldt) {
        return ldt == null ? null : ldt.toInstant(ZoneOffset.UTC);
    }

    private static LocalDateTime toLocalDateTime(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
