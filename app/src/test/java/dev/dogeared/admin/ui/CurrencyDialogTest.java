package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.dom.Element;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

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
    private BiConsumer<String, CurrencyDetails> onSave;

    @BeforeEach
    void setUp() {
        // save() reads UI.getCurrent() via Notification.show(); mock it out like EventsTabTest does
        // so these tests don't depend on Vaadin's UI ThreadLocal.
        notifications = mockStatic(Notification.class);
        UI.setCurrent(new UI());
        onSave = mock(BiConsumer.class);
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
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of("USD", "EUR"), onSave);

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        assertThat(code.isReadOnly()).isFalse();
        // GBP is a supported code not in the taken set -- selecting it must be possible.
        code.setValue("GBP");
        assertThat(code.getValue()).isEqualTo("GBP");
    }

    @Test
    void selectingACode_derivesTheProductIdAndSeedsRegions() {
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of(), onSave);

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
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of(), onSave);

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

        CurrencyDialog dialog = new CurrencyDialog("USD", existing, Set.of("USD"), onSave);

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

        CurrencyDialog dialog = new CurrencyDialog("ZZZ", existing, Set.of("ZZZ"), onSave);

        TextField productId = byLabel(dialog, TextField.class, "eGifter product ID");
        assertThat(productId.getValue()).isEqualTo("LEGACY-ID");
    }

    @Test
    void save_withoutACode_showsANotificationAndDoesNotCallBack() {
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of(), onSave);

        byText(dialog, "Save").click();

        notifications.verify(() -> Notification.show("Currency code is required"));
        verifyNoInteractions(onSave);
    }

    @Test
    void save_handsBackTheUppercasedCodeAndParsedRegions() {
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of(), onSave);

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("EUR");
        IntegerField prizeValue = byLabel(dialog, IntegerField.class, "Prize value");
        prizeValue.setValue(15);
        TextField culture = byLabel(dialog, TextField.class, "Culture");
        culture.setValue("de-DE");
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        regions.setValue(" Germany ,  Austria ,,France");

        byText(dialog, "Save").click();

        verify(onSave).accept(org.mockito.ArgumentMatchers.eq("EUR"),
            org.mockito.ArgumentMatchers.argThat(details ->
                "MGWGCPGREURB".equals(details.geteGifterProductId())
                    && Integer.valueOf(15).equals(details.getPrizeValue())
                    && "de-DE".equals(details.getCulture())
                    && details.getRegions().equals(List.of("Germany", "Austria", "France"))));
    }

    @Test
    void save_withBlankRegions_storesNullNotAnEmptyList() {
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of(), onSave);

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        code.setValue("USD");
        TextField regions = byLabel(dialog, TextField.class, "Regions (comma-separated)");
        regions.setValue("");

        byText(dialog, "Save").click();

        verify(onSave).accept(org.mockito.ArgumentMatchers.eq("USD"),
            org.mockito.ArgumentMatchers.argThat(details -> details.getRegions() == null));
    }

    @Test
    void cancel_closesWithoutCallingBack() {
        CurrencyDialog dialog = new CurrencyDialog(null, null, Set.of(), onSave);
        dialog.open();
        assertThat(dialog.isOpened()).isTrue();

        byText(dialog, "Cancel").click();

        verifyNoInteractions(onSave);
        assertThat(dialog.isOpened()).isFalse();
    }

    @Test
    void whenEveryCurrencyIsAlreadyTaken_theCodeFieldIsInvalid() {
        CurrencyDialog dialog = new CurrencyDialog(null, null,
            Set.of("AUD", "BRL", "CAD", "EUR", "GBP", "INR", "NZD", "USD"), onSave);

        Select<String> code = byLabel(dialog, Select.class, "Currency code");
        assertThat(code.isInvalid()).isTrue();
    }
}
