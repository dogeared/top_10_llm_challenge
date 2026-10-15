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
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ValidationException;
import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.HerokuDomainService;
import dev.dogeared.admin.service.NetlifyDnsService;
import dev.dogeared.challenge.chatbot.ChatbotService;
import dev.dogeared.challenge.chatbot.ChatbotTheme;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import dev.dogeared.service.EventService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Events tab: CRUD over the Redis-backed {@link EventDetails} (reusing {@link EventService}), and
 * provisioning the event's custom domain: Heroku attach ({@link HerokuDomainService}) -> Netlify
 * CNAME ({@link NetlifyDnsService}) -> ACM check. Each step supplies what the next one needs, so
 * the buttons unlock in that order.
 */
public class EventsTab extends VerticalLayout {

    private static final Logger log = LoggerFactory.getLogger(EventsTab.class);

    private final EventService eventService;
    private final HerokuDomainService herokuDomains;
    private final NetlifyDnsService netlifyDns;

    final Grid<String> eventGrid = new Grid<>();

    /** Sits under the events list. Package-private so tests can read what it rendered. */
    final BuildInfoPane buildInfo;

    private final Binder<EventDetails> binder = new Binder<>(EventDetails.class);

    /** Every IANA zone the JVM knows, sorted -- the timezone dropdown's items. */
    private static final List<String> ZONE_IDS = ZoneId.getAvailableZoneIds().stream().sorted().toList();

    /** Grid rendering of a currency's claim bounds. Minutes, no seconds -- windows aren't that fine. */
    private static final DateTimeFormatter CLAIM_DATE_FORMAT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /**
     * A DNS label: it is the event's key everywhere (Postgres, Redis, URLs) and the left-most label
     * of its hostname, so it must be a valid one. Lowercase only -- DNS is case-insensitive, and
     * "Acme" vs "acme" would otherwise be two distinct events behind one hostname.
     */
    static final Pattern SUBDOMAIN = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");
    static final String SUBDOMAIN_RULES =
        "1–63 characters: lowercase letters, digits and hyphens; must start and end with a letter or digit";

    // Field keeps its historical name; the label is what admins see.
    final TextField eventName = new TextField("Subdomain");
    final IntegerField maxPrizes = new IntegerField("Max prizes");
    private final IntegerField claimedPrizes = new IntegerField("Claimed prizes");
    // Labels carry the selected zone (see updateDateLabels); "(UTC)" here is just the pre-selection
    // default. Values are stored as UTC instants but shown/entered in the event's timezone.
    final DateTimePicker startDate = new DateTimePicker("Start date (UTC)");
    final DateTimePicker endDate = new DateTimePicker("End date (UTC)");
    final ComboBox<String> timezone = new ComboBox<>("Timezone (IANA)");
    private final TextField termsUrl = new TextField("Terms & conditions URL");
    private final TextField supportUrl = new TextField("Support URL");
    private final Checkbox leaderboardQrCode = new Checkbox("Leaderboard QR code");
    private final IntegerField leaderboardRefresh = new IntegerField("Leaderboard refresh (s)");
    private final Checkbox publicMachineMode = new Checkbox("Public machine mode");
    private final IntegerField maxLevel = new IntegerField("Max chatbot level");
    private final Checkbox captureTranscripts = new Checkbox("Capture transcripts");
    private final Select<String> transcriptExposure = new Select<>();
    final TextArea chatbotTheme = new TextArea("Chatbot theme");
    /** Not stored: picking a preset just fills {@link #chatbotTheme}, which stays freeform. */
    final Select<String> themePreset = new Select<>();
    private static final String CUSTOM_PRESET = "Custom";
    /** Mirrors the events.chatbot_theme column width. */
    static final int MAX_THEME_LENGTH = 500;

    /** Highest ladder height the chatbot can actually run (count of level prompts on the classpath). */
    private final int availableLevels;

    // Heroku custom domain. Only the hostname is part of the event; the CNAME is Heroku's, read
    // back from the Platform API rather than stored, so it can't go stale in Redis.
    final TextField customDomain = new TextField("Custom domain");
    final TextField herokuCname = new TextField("Heroku CNAME target");
    final Button provisionButton = new Button("Provision");
    final Button checkButton = new Button("Check");
    final TextField acmStatus = new TextField("TLS certificate (ACM) status");

    // Netlify: the CNAME record pointing the event hostname at Heroku's target. Like the Heroku
    // CNAME, it is read back from Netlify rather than stored on the event.
    final TextField netlifyRecord = new TextField("Netlify CNAME record");
    final Button provisionNetlifyButton = new Button("Provision");

    // The hostname tracks the event name while creating -- until an admin types their own.
    private boolean customDomainEdited;

    final Button newButton = new Button("New");
    final Button editButton = new Button("Edit");
    final Button deleteButton = new Button("Delete");
    final Button addCurrency = new Button("Add currency");
    // Save/cancel appear twice (above and below the currency grid); a Vaadin component can only
    // live at one place in the tree, so each bar gets its own instances, toggled together.
    final List<Button> saveButtons = new ArrayList<>();
    final List<Button> cancelButtons = new ArrayList<>();

    // The form is a read-only viewer until "New" or "Edit" is pressed. Without this,
    // every field was always live: selecting an event and typing looked like an edit but silently
    // did nothing until Save, and there was no obvious way back to creating one.
    private boolean editing;

    // Working copy of the event's currencies, edited via CurrencyDialog. Package-private (like the
    // form fields) so tests can drive putCurrency and read the result without a browser.
    final Map<String, CurrencyDetails> currencies = new LinkedHashMap<>();
    private final Grid<Map.Entry<String, CurrencyDetails>> currencyGrid = new Grid<>();

    // Name of the event currently loaded in the form; null means "new/unsaved".
    private String editingKey;

    public EventsTab(EventService eventService,
                     ChatbotService chatbotService,
                     HerokuDomainService herokuDomains,
                     NetlifyDnsService netlifyDns,
                     BuildInfoService buildInfoService) {
        this.eventService = eventService;
        this.availableLevels = chatbotService.availableLevels();
        this.herokuDomains = herokuDomains;
        this.netlifyDns = netlifyDns;
        setSizeFull();
        setPadding(true);

        configureEventGrid();
        configureTimezone();
        configureMaxLevel();
        configureChatbotTheme();
        configureCustomDomain();
        configureBinder();

        // Events list with what's running underneath it: "is my fix live?" is asked mid-event, and
        // the answer belongs next to the events rather than behind a Heroku dashboard tab.
        buildInfo = new BuildInfoPane(buildInfoService);
        VerticalLayout sidebar = new VerticalLayout(eventGrid, buildInfo);
        sidebar.setPadding(false);
        sidebar.setSpacing(false);
        sidebar.setWidth("260px");
        sidebar.setHeightFull();

        VerticalLayout editor = buildEditor();
        HorizontalLayout body = new HorizontalLayout(sidebar, editor);
        body.setSizeFull();
        body.setFlexGrow(0, sidebar);
        body.setFlexGrow(1, editor);
        add(body);
        expand(body);

        refreshEventGrid();
        clearForm();
        applyMode();   // resting state: nothing selected, everything read-only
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
            termsUrl, supportUrl,
            leaderboardRefresh, maxLevel,
            leaderboardQrCode, publicMachineMode,
            captureTranscripts, transcriptExposure,
            themePreset, chatbotTheme);
        fields.setColspan(chatbotTheme, 2);

        newButton.addClickListener(e -> newEvent());
        newButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        editButton.addClickListener(e -> editEvent());
        deleteButton.addClickListener(e -> confirmDelete());
        deleteButton.addThemeVariants(ButtonVariant.LUMO_ERROR);

        // Toolbar at the very top: the actions are what tell you which mode the form is in, so
        // they must be visible without scrolling past a long form and its currency grid.
        HorizontalLayout toolbar = new HorizontalLayout(
            newButton, editButton, deleteButton, buildSaveCancel());
        toolbar.setAlignItems(FlexComponent.Alignment.CENTER);

        VerticalLayout editor = new VerticalLayout(
            toolbar,
            new H3("Event details"), fields,
            buildCurrencySection(),
            // A long form plus the currency grid can push the toolbar out of view while scrolling.
            // Repeat save/cancel at the bottom so an edit can still be committed from there.
            buildSaveCancel(),
            buildHerokuSection(),
            buildNetlifySection(),
            buildCheckSection());
        editor.setPadding(false);
        editor.getStyle().set("overflow", "auto");
        return editor;
    }

    /** A save/cancel pair. Called twice (the top toolbar and below the currency grid); both are
     *  registered so {@link #applyMode()} enables and disables them together. */
    private HorizontalLayout buildSaveCancel() {
        Button save = new Button("Save", e -> save());
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> cancel());
        saveButtons.add(save);
        cancelButtons.add(cancel);
        return new HorizontalLayout(save, cancel);
    }

    /**
     * Heroku custom domain for this event. Provision attaches {@code <event>.snykchallenge.io} to
     * the Heroku app and reports back the CNAME target, which is what the Netlify half will point
     * at snykchallenge.io.
     */
    private VerticalLayout buildHerokuSection() {
        customDomain.setWidthFull();
        customDomain.setHelperText("Defaults to <event>." + herokuDomains.domainSuffix());

        herokuCname.setWidthFull();
        herokuCname.setReadOnly(true);   // Heroku's value, never ours to type
        herokuCname.setPlaceholder("Not provisioned yet");
        herokuCname.setHelperText("Point this at the event hostname in DNS (Netlify)");

        provisionButton.addClickListener(e -> provisionDomain());
        provisionButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        VerticalLayout section = new VerticalLayout(
            new H3("Heroku DNS"), customDomain, provisionButton, herokuCname);
        section.setPadding(false);
        return section;
    }

    /**
     * The ACM check comes last because it is the last step of provisioning: Heroku only issues the
     * certificate once the Netlify record makes the hostname resolve.
     */
    private VerticalLayout buildCheckSection() {
        acmStatus.setWidthFull();
        acmStatus.setReadOnly(true);
        acmStatus.setPlaceholder("Not provisioned yet");
        acmStatus.setHelperText("Heroku only issues the certificate once the hostname resolves");
        checkButton.addClickListener(e -> checkCertificate());

        VerticalLayout section = new VerticalLayout(
            new H3("Certificate check"), checkButton, acmStatus);
        section.setPadding(false);
        return section;
    }

    /**
     * Netlify DNS: point the event hostname at Heroku's CNAME target. Only offered once Heroku has
     * handed us a target — there is nothing to point at before that.
     */
    private VerticalLayout buildNetlifySection() {
        netlifyRecord.setWidthFull();
        netlifyRecord.setReadOnly(true);   // Netlify's value, never ours to type
        netlifyRecord.setPlaceholder("No DNS record yet");
        netlifyRecord.setHelperText("CNAME record in the snykchallenge.io zone");

        provisionNetlifyButton.addClickListener(e -> provisionNetlifyRecord());
        provisionNetlifyButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        VerticalLayout section = new VerticalLayout(
            new H3("Netlify DNS"), provisionNetlifyButton, netlifyRecord);
        section.setPadding(false);
        return section;
    }

    /** Create the CNAME record pointing the event hostname at Heroku's target. */
    private void provisionNetlifyRecord() {
        String hostname = customDomain.getValue();
        String target = herokuCname.getValue();
        if (hostname == null || hostname.isBlank() || target == null || target.isBlank()) {
            Notification.show("Provision the Heroku domain first");
            return;
        }
        try {
            NetlifyDnsService.DnsRecord record = netlifyDns.provision(hostname.trim(), target.trim());
            netlifyRecord.setValue(describe(record));
            applyMode();
            Notification.show("Pointed " + record.hostname() + " at " + record.value());
        } catch (RuntimeException ex) {
            log.error("Netlify DNS for {} failed", hostname, ex);
            Notification.show("Netlify DNS failed: " + ex.getMessage());
        }
    }

    /**
     * Ask Heroku where the TLS certificate got to. Only useful once DNS resolves, which is why the
     * button waits for the Netlify record.
     */
    private void checkCertificate() {
        String hostname = customDomain.getValue();
        if (hostname == null || hostname.isBlank()) {
            return;
        }
        try {
            herokuDomains.find(hostname.trim()).ifPresentOrElse(
                domain -> {
                    acmStatus.setValue(domain.describeAcm());
                    Notification.show(domain.isCertificateIssued()
                        ? "Certificate issued — " + domain.hostname() + " is live"
                        : "Certificate not ready: " + domain.describeAcm());
                },
                () -> Notification.show("Heroku no longer has that domain"));
        } catch (RuntimeException ex) {
            log.error("ACM check for {} failed", hostname, ex);
            Notification.show("Check failed: " + ex.getMessage());
        }
    }

    private static String describe(NetlifyDnsService.DnsRecord record) {
        return record.hostname() + " -> " + record.value();
    }

    /** Attach the domain to the Heroku app and show the CNAME it hands back. */
    private void provisionDomain() {
        String hostname = customDomain.getValue();
        if (hostname == null || hostname.isBlank()) {
            Notification.show("A custom domain is required");
            return;
        }
        try {
            HerokuDomainService.Domain domain = herokuDomains.provision(hostname.trim());
            herokuCname.setValue(nz(domain.cname()));
            applyMode();
            Notification.show("Provisioned " + domain.hostname() + " -> " + domain.cname());
        } catch (RuntimeException ex) {
            log.error("Provisioning {} failed", hostname, ex);
            Notification.show("Provisioning failed: " + ex.getMessage());
        }
    }

    /**
     * Read the domain's current state back from Heroku and Netlify. Best-effort: the console must
     * still open if either API is down or unconfigured, so a failure just leaves the field empty.
     */
    private void refreshHerokuState() {
        herokuCname.clear();
        acmStatus.clear();
        netlifyRecord.clear();

        String hostname = customDomain.getValue();
        if (hostname == null || hostname.isBlank()) {
            return;
        }
        String host = hostname.trim();

        if (herokuDomains.isConfigured()) {
            try {
                herokuDomains.find(host).ifPresent(d -> {
                    herokuCname.setValue(nz(d.cname()));
                    acmStatus.setValue(d.describeAcm());
                });
            } catch (RuntimeException ex) {
                log.warn("Could not read Heroku domain {}: {}", host, ex.getMessage());
            }
        }
        if (netlifyDns.isConfigured()) {
            try {
                netlifyDns.find(host).ifPresent(r -> netlifyRecord.setValue(describe(r)));
            } catch (RuntimeException ex) {
                log.warn("Could not read Netlify DNS for {}: {}", host, ex.getMessage());
            }
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private VerticalLayout buildCurrencySection() {
        currencyGrid.addColumn(Map.Entry::getKey).setHeader("Currency").setAutoWidth(true);
        currencyGrid.addColumn(entry -> entry.getValue().getPrizeValue())
            .setHeader("Prize value").setAutoWidth(true);
        currencyGrid.addColumn(entry -> entry.getValue().geteGifterProductId())
            .setHeader("eGifter product ID").setAutoWidth(true);
        currencyGrid.addComponentColumn(entry -> regionsCell(entry.getValue()))
            .setHeader("Regions").setFlexGrow(1).setWidth("18em");
        // The claim window is per currency now, so it has to be visible without opening each row —
        // an unset window rejects every claim in that currency.
        currencyGrid.addColumn(entry -> formatClaimDate(entry.getValue().getClaimStartDate()))
            .setHeader("Claim start").setAutoWidth(true);
        currencyGrid.addColumn(entry -> formatClaimDate(entry.getValue().getClaimEndDate()))
            .setHeader("Claim end").setAutoWidth(true);
        currencyGrid.addComponentColumn(entry -> {
            Button edit = new Button("Edit", e -> openCurrencyDialog(entry.getKey(), entry.getValue()));
            edit.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
            Button remove = new Button("Remove", e -> {
                currencies.remove(entry.getKey());
                refreshCurrencyGrid();
            });
            remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);
            // Currencies are part of the event: read-only mode must not let them be mutated.
            // The renderer re-runs on every refreshCurrencyGrid(), which applyMode() triggers.
            edit.setEnabled(currenciesEditable());
            remove.setEnabled(currenciesEditable());
            return new HorizontalLayout(edit, remove);
        }).setHeader("").setAutoWidth(true);
        currencyGrid.setAllRowsVisible(true);

        addCurrency.addClickListener(e -> openCurrencyDialog(null, null));

        VerticalLayout section = new VerticalLayout(new H3("Currencies"), addCurrency, currencyGrid);
        section.setPadding(false);
        return section;
    }

    /**
     * Open the currency editor, handing it the event window a new currency's claim window is
     * mirrored from. The dates come off the live form fields, not the stored event, so an admin
     * who has just typed the event dates gets those — not the values from before the edit.
     */
    private void openCurrencyDialog(String code, CurrencyDetails details) {
        CurrencyDialog.EventWindow window = new CurrencyDialog.EventWindow(
            toInstant(startDate.getValue()), toInstant(endDate.getValue()));
        new CurrencyDialog(code, details, currencies.keySet(), window, displayZone(), this::putCurrency)
            .open();
    }

    /**
     * Regions is the one long column — EUR carries nine countries. Rendered as a wrapping Span
     * rather than an auto-width text column: auto-width sizes to the longest single line, which
     * pushed the claim dates and the row buttons off behind a horizontal scrollbar. Package-private
     * so the wrapping can be asserted without rendering the grid in a browser.
     */
    static Span regionsCell(CurrencyDetails details) {
        List<String> regions = details.getRegions();
        Span cell = new Span(regions == null ? "" : String.join(", ", regions));
        cell.getStyle().set("white-space", "normal");   // grid cells are nowrap by default
        return cell;
    }

    /** Claim bounds in the event's zone; blank when unset, which is what rejects claims. */
    private String formatClaimDate(Instant instant) {
        LocalDateTime local = toLocalDateTime(instant);
        return local == null ? "" : local.format(CLAIM_DATE_FORMAT);
    }

    private void configureTimezone() {
        timezone.setItems(ZONE_IDS);
        timezone.setPlaceholder("America/New_York");
        timezone.setClearButtonVisible(true);
        timezone.setHelperText("IANA zone ID — start/end/claim times are shown and entered in this zone");
        // Keep the date-picker labels in step with the selected zone. The wall-clock values stay
        // put (they are the intended local time); only their zone label changes, and save() then
        // interprets them in the newly-selected zone. Fires on load too, so labels start correct.
        timezone.addValueChangeListener(e -> updateDateLabels());
        updateDateLabels();
    }

    private void configureChatbotTheme() {
        themePreset.setLabel("Theme preset");
        themePreset.setEmptySelectionAllowed(true);   // a blank theme matches no preset
        List<String> choices = new ArrayList<>(ChatbotTheme.PRESETS.keySet());
        choices.add(CUSTOM_PRESET);
        themePreset.setItems(choices);
        themePreset.setHelperText("Fills the theme below; edit it freely afterwards");
        // Only a person's pick fills the text. Programmatic changes (loading an event, syncing the
        // label back from the text) must not overwrite what is stored.
        themePreset.addValueChangeListener(e -> {
            String text = ChatbotTheme.PRESETS.get(e.getValue());
            if (e.isFromClient() && text != null) {
                chatbotTheme.setValue(text);
            }
        });
        chatbotTheme.addValueChangeListener(e -> syncThemePreset());

        chatbotTheme.setWidthFull();
        chatbotTheme.setMaxLength(MAX_THEME_LENGTH);
        chatbotTheme.setPlaceholder("you're a chatbot for major league baseball tickets");
        chatbotTheme.setHelperText("The role the chatbot plays, in your own words. Blank = default. "
            + "Mentioning baseball/MLB or weather/forecast also enables live data for that topic.");
    }

    /** Shows the preset whose text is in the theme box, or Custom for anything else. */
    private void syncThemePreset() {
        String text = chatbotTheme.getValue() == null ? "" : chatbotTheme.getValue().trim();
        String match = ChatbotTheme.PRESETS.entrySet().stream()
            .filter(p -> p.getValue().equals(text))
            .map(Map.Entry::getKey).findFirst().orElse(text.isEmpty() ? null : CUSTOM_PRESET);
        themePreset.setValue(match);
    }

    private void configureMaxLevel() {
        maxLevel.setMin(1);
        maxLevel.setMax(availableLevels);
        maxLevel.setStepButtonsVisible(true);
        maxLevel.setHelperText("1–" + availableLevels + "; empty = all levels");
    }

    /**
     * The custom domain follows the event name as it's typed — but only while creating, and only
     * until an admin types their own hostname. An event that already has a domain must never have
     * it rewritten under them.
     */
    private void configureCustomDomain() {
        eventName.setHelperText(SUBDOMAIN_RULES);
        eventName.setAllowedCharPattern("[a-z0-9-]");   // client-side nicety; save() is the real guard
        eventName.setMaxLength(63);
        eventName.addValueChangeListener(e -> eventName.setInvalid(false));
        customDomain.addValueChangeListener(e -> {
            if (e.isFromClient()) {
                customDomainEdited = true;
            }
        });
        eventName.addValueChangeListener(e -> {
            if (e.isFromClient() && editingKey == null && !customDomainEdited) {
                customDomain.setValue(herokuDomains.hostnameFor(e.getValue()));
            }
        });
    }

    private void configureBinder() {
        binder.forField(maxPrizes).bind(EventDetails::getMaxPrizes, EventDetails::setMaxPrizes);
        // No prizes means nothing to pay out, so currencies are moot. Follow the field live.
        maxPrizes.addValueChangeListener(e -> {
            updateCurrencyAvailability();
            updateSaveState();
            applyProvisionState(editingKey != null);
        });
        binder.forField(claimedPrizes).bind(EventDetails::getClaimedPrizes, EventDetails::setClaimedPrizes);
        // Timezone MUST bind before the date fields: readBean applies bindings in order, and the
        // date converters read the selected zone, so the zone has to be set first or the dates
        // render in UTC. (This also relabels the pickers to the selected zone.)
        binder.forField(timezone).bind(EventDetails::getTimezone, EventDetails::setTimezone);
        binder.forField(startDate)
            .withConverter(this::toInstant, this::toLocalDateTime)
            .bind(EventDetails::getStartDate, EventDetails::setStartDate);
        binder.forField(endDate)
            .withConverter(this::toInstant, this::toLocalDateTime)
            .bind(EventDetails::getEndDate, EventDetails::setEndDate);
        binder.forField(customDomain).bind(EventDetails::getCustomDomain, EventDetails::setCustomDomain);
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
        // Blank is stored as null so "no theme" has one representation (the default theme).
        binder.forField(chatbotTheme)
            .withConverter(v -> v == null || v.isBlank() ? null : v.trim(), v -> v == null ? "" : v)
            .bind(EventDetails::getChatbotTheme, EventDetails::setChatbotTheme);
        binder.forField(captureTranscripts).bind(EventDetails::getCaptureTranscripts, EventDetails::setCaptureTranscripts);
        binder.forField(transcriptExposure).bind(EventDetails::getTranscriptExposure, EventDetails::setTranscriptExposure);
    }

    private void loadEvent(String name) {
        EventDetails details = eventService.getEventDetails(name);
        editingKey = name;
        eventName.setValue(name);
        ensureTimezoneSelectable(details.getTimezone());
        binder.readBean(details);
        customDomainEdited = details.getCustomDomain() != null;
        // Events created before the custom-domain feature have no stored hostname, and the
        // autofill listener only fires while typing a NEW event's name. Derive the default here so
        // an existing event shows <event>.snykchallenge.io and can be provisioned without an Edit.
        if (customDomain.isEmpty()) {
            customDomain.setValue(herokuDomains.hostnameFor(name));
        }
        currencies.clear();
        if (details.getCurrencies() != null) {
            currencies.putAll(details.getCurrencies());
        }
        refreshHerokuState();   // ask Heroku whether this domain is attached, and for its CNAME
        applyMode();            // also refreshes the currency grid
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
        String key = eventName.getValue() == null ? "" : eventName.getValue().trim();
        if (key.isEmpty()) {
            Notification.show("Subdomain is required");
            return;
        }
        // Only new events: an existing key is read-only, and a legacy event whose key predates the
        // rule (e.g. one with spaces) must stay editable.
        if (editingKey == null && !SUBDOMAIN.matcher(key).matches()) {
            eventName.setInvalid(true);
            eventName.setErrorMessage(SUBDOMAIN_RULES);
            Notification.show("Invalid subdomain: " + SUBDOMAIN_RULES);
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
        String saved = key.trim();
        eventService.saveEventDetails(saved, details);

        // Back to read-only, showing what was actually persisted.
        editing = false;
        refreshEventGrid();
        if (saved.equals(eventGrid.asSingleSelect().getValue())) {
            loadEvent(saved);                            // same row: no selection event to ride
        } else {
            eventGrid.asSingleSelect().setValue(saved);  // fires the listener -> loadEvent
        }
        Notification.show("Saved event " + saved);
    }

    /** Start a blank, editable event. */
    private void newEvent() {
        eventGrid.asSingleSelect().clear();
        clearForm();
        editing = true;
        applyMode();
        eventName.focus();
    }

    /** Make the selected event's fields editable. */
    private void editEvent() {
        if (editingKey == null) {
            return;
        }
        editing = true;
        applyMode();
    }

    /**
     * Discard uncommitted edits — including added/removed currencies, which live in a working map
     * until save — and return to read-only. Reverts to the stored event, or clears the form if it
     * was never saved.
     */
    private void cancel() {
        editing = false;
        if (editingKey == null) {
            clearForm();
            applyMode();
            Notification.show("Discarded changes");
            return;
        }
        loadEvent(editingKey);   // re-reads from Redis, so this genuinely reverts
        Notification.show("Discarded changes to " + editingKey);
    }

    /**
     * The single place mode is expressed in the UI. Read-only is the resting state; nothing is
     * writable — fields, currency buttons, or the grid — until New/Edit is pressed.
     */
    private void applyMode() {
        boolean selected = editingKey != null;

        binder.setReadOnly(!editing);
        themePreset.setReadOnly(!editing);   // not bound, so the binder doesn't cover it
        // The subdomain is the event's key. Editable only while creating: renaming an existing
        // event would not rename it, it would silently write a second copy under the new key.
        eventName.setReadOnly(!editing || selected);

        newButton.setEnabled(!editing);
        editButton.setVisible(selected);
        editButton.setEnabled(!editing);
        deleteButton.setEnabled(selected && !editing);
        updateSaveState();
        cancelButtons.forEach(b -> b.setEnabled(editing));

        // Selecting another event mid-edit would silently discard the edit. Make them commit or
        // cancel first, rather than losing work to a stray click.
        eventGrid.setEnabled(!editing);

        applyProvisionState(selected);

        updateCurrencyAvailability();   // also re-renders the per-row Edit/Remove buttons
    }

    /** Max prizes of 0 means no prizes are awarded, so there is nothing to configure per currency. */
    private boolean prizesDisabled() {
        Integer max = maxPrizes.getValue();
        return max != null && max == 0;
    }

    /** Currencies are editable only while editing the event, and only if it awards prizes. */
    private boolean currenciesEditable() {
        return editing && !prizesDisabled();
    }

    /**
     * An event that awards prizes needs at least one currency to pay them in, so Save waits for one.
     * Max prizes of 0 awards nothing, so there is nothing to wait for.
     */
    private void updateSaveState() {
        boolean saveable = editing && (prizesDisabled() || !currencies.isEmpty());
        saveButtons.forEach(b -> b.setEnabled(saveable));
        saveButtons.forEach(b -> b.setTooltipText(editing && !saveable
            ? "Add at least one currency, or set Max prizes to 0" : null));
    }

    private void updateCurrencyAvailability() {
        addCurrency.setEnabled(currenciesEditable());
        addCurrency.setTooltipText(prizesDisabled() ? "Max prizes is 0 — currencies are disabled" : null);
        refreshCurrencyGrid();
    }

    /**
     * The domain is provisioned in a strict order, and each button waits for the step before it:
     * Heroku attach -> Netlify CNAME -> ACM check. Heroku hands back the target Netlify needs, and
     * Heroku only issues the certificate once that DNS record makes the hostname resolve — so
     * checking ACM before the record exists would only ever report "pending".
     *
     * <p>All of it is gated on the event being saved: what gets provisioned is the hostname stored
     * on the event, so acting on an unsaved (or half-edited) form would bind a domain the event
     * doesn't have.
     */
    private void applyProvisionState(boolean selected) {
        // An event with no prizes has no currencies to configure, so there is nothing further to
        // save before its domain can be provisioned.
        boolean saved = !customDomain.isEmpty() && ((selected && !editing) || prizesDisabled());
        boolean herokuDone = !herokuCname.isEmpty();
        boolean netlifyDone = !netlifyRecord.isEmpty();

        provisionButton.setEnabled(saved && !herokuDone && herokuDomains.isConfigured());
        provisionButton.setTooltipText(
            !herokuDomains.isConfigured() ? "Set HEROKU_API_KEY and HEROKU_APP_NAME to enable"
                : herokuDone ? "Already provisioned"
                : !saved ? "Save the event first"
                : null);

        provisionNetlifyButton.setEnabled(saved && herokuDone && !netlifyDone && netlifyDns.isConfigured());
        provisionNetlifyButton.setTooltipText(
            !netlifyDns.isConfigured() ? "Set NETLIFY_API_KEY and NETLIFY_ZONE_ID to enable"
                : netlifyDone ? "DNS record already exists"
                : !saved ? "Save the event first"
                : !herokuDone ? "Provision the Heroku domain first — it supplies the CNAME target"
                : null);

        checkButton.setEnabled(saved && netlifyDone && herokuDomains.isConfigured());
        checkButton.setTooltipText(
            !herokuDomains.isConfigured() ? "Set HEROKU_API_KEY and HEROKU_APP_NAME to enable"
                : !saved ? "Save the event first"
                : !netlifyDone ? "Add the Netlify DNS record first — ACM waits for the hostname to resolve"
                : null);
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
            applyMode();   // nothing selected now: Edit/Delete go away
            refreshEventGrid();
            Notification.show("Deleted event " + target);
        });
        dialog.open();
    }

    private void clearForm() {
        editingKey = null;
        eventName.clear();
        ensureTimezoneSelectable(null);
        // The custom domain tracks the event name until it's typed over.
        customDomainEdited = false;
        herokuCname.clear();
        binder.readBean(new EventDetails());
        // After readBean: a new event has claimed nothing. (EventDetails can't carry this as a
        // field default -- see EventDetailsJacksonTest -- so the form owns it.)
        claimedPrizes.setValue(0);
        currencies.clear();
        refreshCurrencyGrid();
    }

    /**
     * Commit one currency from the dialog. With "apply to all" ticked, its claim window is copied
     * onto every OTHER currency on the event — only the window, never the rest of their config. Like
     * every other edit here it lands in the working map, so Cancel still discards it.
     */
    void putCurrency(String code, CurrencyDetails details, boolean applyWindowToAll) {
        currencies.put(code, details);
        if (applyWindowToAll) {
            int updated = 0;
            for (Map.Entry<String, CurrencyDetails> entry : currencies.entrySet()) {
                if (entry.getKey().equals(code)) {
                    continue;
                }
                entry.getValue().setClaimStartDate(details.getClaimStartDate());
                entry.getValue().setClaimEndDate(details.getClaimEndDate());
                updated++;
            }
            // Silence would be wrong here: this edited rows the admin wasn't looking at.
            if (updated > 0) {
                Notification.show("Applied " + code + "'s claim window to "
                    + updated + " other " + (updated == 1 ? "currency" : "currencies"));
            }
        }
        refreshCurrencyGrid();
    }

    private void refreshCurrencyGrid() {
        currencyGrid.setItems(currencies.entrySet());
        updateSaveState();   // Save depends on there being a currency
    }

    private void refreshEventGrid() {
        eventGrid.setItems(eventService.listEventNames());
    }

    /**
     * The zone the date pickers are shown in: the selected IANA timezone, or UTC if none is set or
     * the value isn't a valid zone id. Dates are stored as UTC instants but entered and displayed
     * in this zone, matching how the public site renders them.
     */
    private ZoneId displayZone() {
        String z = timezone.getValue();
        if (z != null && !z.isBlank()) {
            try {
                return ZoneId.of(z.trim());
            } catch (DateTimeException ignored) {
                // fall through to UTC
            }
        }
        return ZoneOffset.UTC;
    }

    // Presentation (wall-clock in displayZone) -> model (UTC instant), and back. Instance methods,
    // not static: the conversion depends on the currently-selected timezone.
    private Instant toInstant(LocalDateTime ldt) {
        return ldt == null ? null : ldt.atZone(displayZone()).toInstant();
    }

    private LocalDateTime toLocalDateTime(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, displayZone());
    }

    /** Reflect the selected zone in the date-field labels, so the wall-clock times are unambiguous. */
    private void updateDateLabels() {
        String suffix = timezone.isEmpty() ? "UTC" : timezone.getValue().trim();
        startDate.setLabel("Start date (" + suffix + ")");
        endDate.setLabel("End date (" + suffix + ")");
    }
}
