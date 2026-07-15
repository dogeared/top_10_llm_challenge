package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import dev.dogeared.model.CurrencyDefaults;
import dev.dogeared.model.EventDetails.CurrencyDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Modal editor for a single currency entry (currency code + {@link CurrencyDetails}).
 * On save it hands the code and a fresh details object back to the caller.
 *
 * <p>The code is chosen from {@link CurrencyDefaults}, which also supplies the eGifter product ID
 * (read-only -- it is a property of the currency, not something to be typed) and seeds the regions,
 * which stay editable so an event can run in a subset of them.
 */
public class CurrencyDialog extends Dialog {

    /**
     * @param existingCode the currency being edited, or null to add a new one
     * @param takenCodes   codes already on the event; excluded from the dropdown when adding, so a
     *                     new entry can't silently overwrite an existing one
     */
    public CurrencyDialog(String existingCode,
                          CurrencyDetails existing,
                          Set<String> takenCodes,
                          BiConsumer<String, CurrencyDetails> onSave) {
        boolean isNew = existingCode == null;
        setHeaderTitle(isNew ? "Add currency" : "Edit currency " + existingCode);

        Select<String> code = new Select<>();
        code.setLabel("Currency code");
        TextField productId = new TextField("eGifter product ID");
        productId.setReadOnly(true);
        // Whole currency units, NOT cents: this value is sent verbatim to eGifter as the gift
        // card's face value (EGifterOrdersRequest#from -> LineItem.value, no conversion), and
        // event-util reports payouts as `claimCount * prizeValue` dollars. 15 == a $15 card.
        IntegerField prizeValue = new IntegerField("Prize value");
        prizeValue.setHelperText("Whole currency units — 15 = $15, not cents");
        TextField culture = new TextField("Culture");
        TextField regions = new TextField("Regions (comma-separated)");

        CurrencyDetails source = existing != null ? existing : new CurrencyDetails();

        if (isNew) {
            List<String> available = CurrencyDefaults.codes().stream()
                .filter(c -> takenCodes == null || !takenCodes.contains(c))
                .toList();
            code.setItems(available);
            if (available.isEmpty()) {
                code.setErrorMessage("Every supported currency is already on this event");
                code.setInvalid(true);
            }
        } else {
            // An event may carry a code we no longer have defaults for; keep it selectable
            // (as the only option) rather than dropping it on the floor.
            code.setItems(List.of(existingCode));
            code.setValue(existingCode);
            code.setReadOnly(true);
        }

        code.addValueChangeListener(e -> {
            // The product ID always tracks the selected code. For a legacy entry whose code has
            // no defaults, fall back to what was stored so editing doesn't erase the value.
            productId.setValue(productIdFor(e.getValue(), source.geteGifterProductId()));
            // Seed the regions too, but never clobber regions already typed.
            if (regions.isEmpty()) {
                regions.setValue(defaultRegions(e.getValue()));
            }
        });

        productId.setValue(productIdFor(existingCode, source.geteGifterProductId()));
        if (source.getRegions() != null) {
            regions.setValue(String.join(", ", source.getRegions()));
        } else if (!isNew) {
            regions.setValue(defaultRegions(existingCode));
        }

        if (source.getPrizeValue() != null) {
            prizeValue.setValue(source.getPrizeValue());
        }
        culture.setValue(nz(source.getCulture()));

        FormLayout form = new FormLayout(code, productId, prizeValue, culture, regions);
        add(form);

        Button save = new Button("Save", e -> {
            String c = code.getValue();
            if (c == null || c.isBlank()) {
                Notification.show("Currency code is required");
                return;
            }
            CurrencyDetails out = new CurrencyDetails();
            out.seteGifterProductId(emptyToNull(productId.getValue()));
            out.setPrizeValue(prizeValue.getValue());
            out.setCulture(emptyToNull(culture.getValue()));
            out.setRegions(parseRegions(regions.getValue()));
            onSave.accept(c.trim().toUpperCase(), out);
            close();
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> close());
        getFooter().add(cancel, save);
    }

    private static String productIdFor(String code, String storedFallback) {
        return CurrencyDefaults.forCode(code)
            .map(CurrencyDefaults.Defaults::eGifterProductId)
            .orElseGet(() -> nz(storedFallback));
    }

    private static String defaultRegions(String code) {
        return CurrencyDefaults.forCode(code)
            .map(d -> String.join(", ", d.regions()))
            .orElse("");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static List<String> parseRegions(String csv) {
        if (csv == null || csv.isBlank()) {
            return null;
        }
        List<String> regions = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                regions.add(trimmed);
            }
        }
        return regions.isEmpty() ? null : regions;
    }
}
