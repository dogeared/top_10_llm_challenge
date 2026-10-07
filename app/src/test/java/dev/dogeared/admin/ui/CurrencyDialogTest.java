package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.dom.Element;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * CurrencyDialog exposes no package-private fields (unlike EventsTab), so these tests locate its
 * fields/buttons by walking the component's element tree -- this works even for the dialog footer,
 * whose buttons live under a non-Component wrapper that a plain Component#getChildren() walk would
 * not reach.
 */
@SuppressWarnings("unchecked")
class CurrencyDialogTest {

    private MockedStatic<Notification> notifications;
    private CurrencyDialog.SaveHandler onSave;

    // The event whose window a new currency mirrors. A non-UTC zone on purpose: the pickers show
    // wall-clock in the event's zone while the model stores UTC instants, and a UTC-only fixture
    // would let a missing conversion pass.
    private static final ZoneId ZONE = ZoneId.of("America/New_York");
    private static final Instant EVENT_START = Instant.parse("2026-03-02T14:00:00Z");
    private static final Instant EVENT_END = Instant.parse("2026-03-06T22:30:00Z");

    private CurrencyDialog dialog(String code, CurrencyDetails existing, Set<String> taken) {
        return new CurrencyDialog(code, existing, taken,
            new CurrencyDialog.EventWindow(EVENT_START, EVENT_END), ZONE, onSave);
    }

    private static DateTimePicker claimStart(CurrencyDialog dialog) {
        return byLabel(dialog, DateTimePicker.class, "Prize claim start (America/New_York)");
    }

    private static DateTimePicker claimEnd(CurrencyDialog dialog) {
        return byLabel(dialog, DateTimePicker.class, "Prize claim end (America/New_York)");
    }

    private static Checkbox applyToAll(CurrencyDialog dialog) {
        return findAll(dialog, Checkbox.class).stream()
            .filter(c -> "Apply to all".equals(c.getLabel()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No \"Apply to all\" checkbox"));
    }

    @BeforeEach
    void setUp() {
        // save() reads UI.getCurrent() via Notification.show(); mock it out like EventsTabTest does
        // so these tests don't depend on Vaadin's UI ThreadLocal.
        notifications = mockStatic(Notification.class);
        UI.setCurrent(new UI());
        onSave = mock(CurrencyDialog.SaveHandler.class);
    }

    @AfterEach
    void tearDown() {
        notifications.close();
        UI.setCurrent(null);
    }

    private static <T extends Component> List<T> findAll(Component root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root.getElement(), type, found);
        return found;
    }

    private static <T extends Component> void collect(Element element, Class<T> type, List<T> found) {
        element.getComponent().filter(type::isInstance).map(type::cast).ifPresent(found::add);
        element.getChildren().forEach(child -> collect(child, type, found));
    }

    private static <T extends Component & HasLabel> T byLabel(Component root, Class<T> type, String label) {
        return findAll(root, type).stream()
            .filter(c -> label.equals(c.getLabel()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No " + type.getSimpleName() + " labelled '" + label + "'"));
    }

    /**
     * The footer (Save/Cancel) is rendered into its own root element that is never attached under
     * the dialog's own element -- Vaadin wires it into the overlay only when the dialog actually
     * opens client-side. Search it separately rather than assuming a single element tree.
     */
    private static Button byText(CurrencyDialog dialog, String text) {
        List<Button> candidates = new ArrayList<>(findAll(dialog, Button.class));
        collect(dialog.getFooter().getElement(), Button.class, candidates);
        return candidates.stream()
            .filter(b -> text.equals(b.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No button labelled '" + text + "'"));
    }

    @Test
    void addingANewCurrency_offersOnlyUntakenCodes() {
        CurrencyDialog dialog = dialog(null, null, Set.of("USD", "EUR"));

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        assertThat(code.isReadOnly()).isFalse();
        // GBP is a supported code not in the taken set -- selecting it must be possible.
        code.setValue("GBP");
        assertThat(code.getValue()).isEqualTo("GBP");
    }

    @Test
    void selectingACode_derivesTheProductIdAndSeedsRegions() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("AUD");

        TextField productId = byLabel(dialog, TextField.class, "eGifter product ID");
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        assertThat(productId.getValue()).isEqualTo("MGWGCPGRAUD");
        assertThat(regions.getValue()).isEqualTo("Australia");
        assertThat(productId.isReadOnly()).isTrue();   // derived, never typed
    }

    @Test
    void typedOverRegions_areNotClobberedByASubsequentCodeChange() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");

        code.setValue("USD");
        regions.setValue("Custom region");
        code.setValue("CAD");   // second selection must not overwrite what was typed

        assertThat(regions.getValue()).isEqualTo("Custom region");
    }

    @Test
    void editingAnExistingCurrency_lockedCodeAndPrefilledFields() {
        CurrencyDetails existing = new CurrencyDetails();
        existing.seteGifterProductId("CUSTOM-ID");
        existing.setPrizeValue(25);
        existing.setCulture("en-US");
        existing.setRegions(List.of("United States of America", "Canada"));

        CurrencyDialog dialog = dialog("USD", existing, Set.of("USD"));

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        assertThat(code.getValue()).isEqualTo("USD");
        assertThat(code.isReadOnly()).isTrue();   // renaming would not rename the entry

        TextField productId = byLabel(dialog, TextField.class, "eGifter product ID");
        // USD has defaults, so the derived product id (not the stored one) wins.
        assertThat(productId.getValue()).isEqualTo("MGWGCPB");

        IntegerField prizeValue = byLabel(dialog, IntegerField.class, "Prize value");
        assertThat(prizeValue.getValue()).isEqualTo(25);

        TextField culture = byLabel(dialog, TextField.class, "Culture");
        assertThat(culture.getValue()).isEqualTo("en-US");

        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        assertThat(regions.getValue()).isEqualTo("United States of America, Canada");
    }

    /** A legacy code with no CurrencyDefaults entry must keep its stored product id, not blank it. */
    @Test
    void editingALegacyCurrency_keepsTheStoredProductIdWhenThereAreNoDefaults() {
        CurrencyDetails existing = new CurrencyDetails();
        existing.seteGifterProductId("LEGACY-ID");

        CurrencyDialog dialog = dialog("ZZZ", existing, Set.of("ZZZ"));

        TextField productId = byLabel(dialog, TextField.class, "eGifter product ID");
        assertThat(productId.getValue()).isEqualTo("LEGACY-ID");
    }

    @Test
    void save_withoutACode_showsANotificationAndDoesNotCallBack() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        byText(dialog, "Save").click();

        notifications.verify(() -> Notification.show("Currency code is required"));
        verifyNoInteractions(onSave);
    }

    @Test
    void save_withoutAPrizeValue_isRejected() {
        CurrencyDialog dialog = dialog(null, null, Set.of());
        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("EUR");

        byText(dialog, "Save").click();

        notifications.verify(() -> Notification.show("Prize value is required"));
        assertThat(byLabel(dialog, IntegerField.class, "Prize value").isInvalid()).isTrue();
        verifyNoInteractions(onSave);
    }

    @Test
    void save_handsBackTheUppercasedCodeAndParsedRegions() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("EUR");
        IntegerField prizeValue = byLabel(dialog, IntegerField.class, "Prize value");
        prizeValue.setValue(15);
        TextField culture = byLabel(dialog, TextField.class, "Culture");
        culture.setValue("de-DE");
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        regions.setValue(" Germany ,  Austria ,,France");

        byText(dialog, "Save").click();

        verify(onSave).onSave(org.mockito.ArgumentMatchers.eq("EUR"),
            org.mockito.ArgumentMatchers.argThat(details ->
                "MGWGCPGREURB".equals(details.geteGifterProductId())
                    && Integer.valueOf(15).equals(details.getPrizeValue())
                    && "de-DE".equals(details.getCulture())
                    && details.getRegions().equals(List.of("Germany", "Austria", "France"))),
            org.mockito.ArgumentMatchers.eq(false));
    }

    @Test
    void save_withBlankRegions_storesNullNotAnEmptyList() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("USD");
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        regions.setValue("");

        byLabel(dialog, IntegerField.class, "Prize value").setValue(15);
        byText(dialog, "Save").click();

        verify(onSave).onSave(org.mockito.ArgumentMatchers.eq("USD"),
            org.mockito.ArgumentMatchers.argThat(details -> details.getRegions() == null),
            org.mockito.ArgumentMatchers.eq(false));
    }

    @Test
    void cancel_closesWithoutCallingBack() {
        CurrencyDialog dialog = dialog(null, null, Set.of());
        dialog.open();
        assertThat(dialog.isOpened()).isTrue();

        byText(dialog, "Cancel").click();

        verifyNoInteractions(onSave);
        assertThat(dialog.isOpened()).isFalse();
    }

    // --- per-currency prize-claim window ---

    @Test
    void aNewCurrency_mirrorsTheEventWindow_shownAsWallClockInTheEventZone() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        assertThat(claimStart(dialog).getValue())
            .isEqualTo(LocalDateTime.ofInstant(EVENT_START, ZONE));
        assertThat(claimEnd(dialog).getValue())
            .isEqualTo(LocalDateTime.ofInstant(EVENT_END, ZONE));
    }

    @Test
    void save_convertsTheMirroredWindowBackToTheEventInstants() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("USD");

        byLabel(dialog, IntegerField.class, "Prize value").setValue(15);
        byText(dialog, "Save").click();

        // Untouched pickers must round-trip to exactly the event's instants — a zone mismatch
        // between display and save would shift the window by the UTC offset.
        verify(onSave).onSave(org.mockito.ArgumentMatchers.eq("USD"),
            org.mockito.ArgumentMatchers.argThat(details ->
                EVENT_START.equals(details.getClaimStartDate())
                    && EVENT_END.equals(details.getClaimEndDate())),
            org.mockito.ArgumentMatchers.eq(false));
    }

    @Test
    void anExistingCurrencysOwnWindow_isNotOverwrittenByTheEventWindow() {
        Instant ownStart = Instant.parse("2026-03-03T09:00:00Z");
        Instant ownEnd = Instant.parse("2026-03-04T09:00:00Z");
        CurrencyDetails existing = new CurrencyDetails();
        existing.setClaimStartDate(ownStart);
        existing.setClaimEndDate(ownEnd);

        CurrencyDialog dialog = dialog("USD", existing, Set.of("USD"));

        assertThat(claimStart(dialog).getValue()).isEqualTo(LocalDateTime.ofInstant(ownStart, ZONE));
        assertThat(claimEnd(dialog).getValue()).isEqualTo(LocalDateTime.ofInstant(ownEnd, ZONE));
    }

    /** An event that predates per-currency windows: seed rather than leave blank (blank = no claims). */
    @Test
    void anExistingCurrencyWithNoWindow_isSeededFromTheEventWindow() {
        CurrencyDetails existing = new CurrencyDetails();
        existing.setPrizeValue(15);

        CurrencyDialog dialog = dialog("USD", existing, Set.of("USD"));

        assertThat(claimStart(dialog).getValue()).isEqualTo(LocalDateTime.ofInstant(EVENT_START, ZONE));
        assertThat(claimEnd(dialog).getValue()).isEqualTo(LocalDateTime.ofInstant(EVENT_END, ZONE));
    }

    @Test
    void aNewCurrency_onAnEventWithNoDatesYet_hasABlankWindow() {
        CurrencyDialog dialog = new CurrencyDialog(
            null, null, Set.of(), CurrencyDialog.EventWindow.EMPTY, ZONE, onSave);

        assertThat(claimStart(dialog).getValue()).isNull();
        assertThat(claimEnd(dialog).getValue()).isNull();
    }

    @Test
    void save_withTheClaimEndBeforeTheStart_showsANotificationAndDoesNotCallBack() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("USD");
        claimEnd(dialog).setValue(claimStart(dialog).getValue().minusDays(1));

        byLabel(dialog, IntegerField.class, "Prize value").setValue(15);
        byText(dialog, "Save").click();

        notifications.verify(() -> Notification.show("Prize claim end must be after the start"));
        verifyNoInteractions(onSave);
    }

    // --- "apply to all" ---

    @Test
    void applyToAll_isOffByDefault_soAWindowStaysOnItsOwnCurrency() {
        CurrencyDialog dialog = dialog(null, null, Set.of("EUR"));

        assertThat(applyToAll(dialog).getValue()).isFalse();
    }

    @Test
    void save_withApplyToAllTicked_flagsTheHandler() {
        CurrencyDialog dialog = dialog("USD", new CurrencyDetails(), Set.of("USD", "EUR"));

        applyToAll(dialog).setValue(true);
        byLabel(dialog, IntegerField.class, "Prize value").setValue(15);
        byText(dialog, "Save").click();

        // The dialog only reports the intent — the copy is EventsTab's, since it holds the others.
        verify(onSave).onSave(org.mockito.ArgumentMatchers.eq("USD"),
            org.mockito.ArgumentMatchers.any(CurrencyDetails.class),
            org.mockito.ArgumentMatchers.eq(true));
    }

    @Test
    void applyToAll_isNotReportedWhenTheSaveIsRejected() {
        CurrencyDialog dialog = dialog(null, null, Set.of("EUR"));

        applyToAll(dialog).setValue(true);   // no currency code selected, so Save must bail
        byText(dialog, "Save").click();

        notifications.verify(() -> Notification.show("Currency code is required"));
        verifyNoInteractions(onSave);
    }

    // --- layout ---

    /**
     * The claim window shares one row under a full-width regions field, with the checkbox beside the
     * end date. Asserted structurally (colspan + the wrapper the two share) because the row/column
     * placement itself is what was asked for, and it only holds while those two facts hold.
     */
    @Test
    void theClaimWindowSitsOnOneRowUnderAFullWidthRegionsField() {
        CurrencyDialog dialog = dialog(null, null, Set.of());

        FormLayout form = findAll(dialog, FormLayout.class).getFirst();
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        assertThat(form.getColspan(regions)).isEqualTo(2);   // full width -> claim fields start a row

        // claimStart is a direct form child; claimEnd + the checkbox share a wrapper, which puts
        // them in the row's second column rather than on a row of their own.
        assertThat(form.getChildren()).contains(claimStart(dialog));
        assertThat(claimEnd(dialog).getParent()).isPresent();
        Component endWrapper = claimEnd(dialog).getParent().orElseThrow();
        assertThat(endWrapper).isInstanceOf(HorizontalLayout.class);
        assertThat(endWrapper.getChildren()).contains(applyToAll(dialog));
        assertThat(form.getChildren()).contains(endWrapper);
    }

    @Test
    void whenEveryCurrencyIsAlreadyTaken_theCodeFieldIsInvalid() {
        CurrencyDialog dialog = dialog(null, null,
            Set.of("AUD", "BRL", "CAD", "EUR", "GBP", "INR", "NZD", "USD"));

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        assertThat(code.isInvalid()).isTrue();
    }
}
