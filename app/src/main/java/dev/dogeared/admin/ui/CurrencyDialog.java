package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import dev.dogeared.model.EventDetails.CurrencyDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Modal editor for a single currency entry (currency code + {@link CurrencyDetails}).
 * On save it hands the code and a fresh details object back to the caller.
 */
public class CurrencyDialog extends Dialog {

    public CurrencyDialog(String existingCode,
                          CurrencyDetails existing,
                          BiConsumer<String, CurrencyDetails> onSave) {
        boolean isNew = existingCode == null;
        setHeaderTitle(isNew ? "Add currency" : "Edit currency " + existingCode);

        TextField code = new TextField("Currency code");
        code.setPlaceholder("USD");
        TextField productId = new TextField("eGifter product ID");
        IntegerField prizeValue = new IntegerField("Prize value (cents)");
        TextField culture = new TextField("Culture");
        TextField regions = new TextField("Regions (comma-separated)");

        if (!isNew) {
            code.setValue(existingCode);
            code.setReadOnly(true);
        }
        CurrencyDetails source = existing != null ? existing : new CurrencyDetails();
        productId.setValue(nz(source.geteGifterProductId()));
        if (source.getPrizeValue() != null) {
            prizeValue.setValue(source.getPrizeValue());
        }
        culture.setValue(nz(source.getCulture()));
        if (source.getRegions() != null) {
            regions.setValue(String.join(", ", source.getRegions()));
        }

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
