package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import dev.dogeared.model.CurrencyDefaults;
import dev.dogeared.model.EventDetails.CurrencyDetails;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Modal editor for a single currency entry (currency code + {@link CurrencyDetails}).
 * On save it hands the code and a fresh details object back to the caller.
 *
 * <p>The code is chosen from {@link CurrencyDefaults}, which also supplies the eGifter product ID
 * (read-only -- it is a property of the currency, not something to be typed) and seeds the regions,
 * which stay editable so an event can run in a subset of them.
 *
 * <p>The prize-claim window lives here rather than on the event: currencies can have different
 * fulfilment deadlines. A new currency's window is seeded from the event's start/end dates -- the
 * usual case -- and can then be narrowed per currency. "Apply to all" pushes the window onto every
 * other currency on the event, for when they do all share one.
 */
public class CurrencyDialog extends Dialog {

    /**
     * What Save hands back: the code, its details, and whether the claim window should be copied
     * onto every other currency on the event ("apply to all"). A {@code BiConsumer} can't carry
     * that third value, and the copy is the caller's to make -- only it holds the other currencies.
     */
    @FunctionalInterface
    public interface SaveHandler {
        void onSave(String code, CurrencyDetails details, boolean applyWindowToAllCurrencies);
    }

    /**
     * @param existingCode  the currency being edited, or null to add a new one
     * @param takenCodes    codes already on the event; excluded from the dropdown when adding, so a
     *                      new entry can't silently overwrite an existing one
     * @param window        the event's start/end dates, mirrored onto a NEW currency's claim window
     * @param displayZone   the event's timezone; claim times are entered and shown as wall-clock in
     *                      it and stored as UTC instants, matching the event date fields
     */
    public CurrencyDialog(String existingCode,
                          CurrencyDetails existing,
                          Set<String> takenCodes,
                          EventWindow window,
                          ZoneId displayZone,
                          SaveHandler onSave) {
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
        prizeValue.setRequiredIndicatorVisible(true);
        TextField culture = new TextField("Culture");
        TextField regions = new TextField("Regions (comma-separated)");
        String zoneLabel = displayZone == null ? "UTC" : displayZone.getId();
        DateTimePicker claimStart = new DateTimePicker("Prize claim start (" + zoneLabel + ")");
        claimStart.setHelperText("Claims in this currency are rejected outside this window");
        DateTimePicker claimEnd = new DateTimePicker("Prize claim end (" + zoneLabel + ")");
        // Most events run one shared window; this saves reopening the dialog per currency. It only
        // copies the window — every other field stays each currency's own.
        Checkbox applyToAll = new Checkbox("Apply to all");
        applyToAll.setTooltipText(
            "Also set this claim window on every other currency on the event");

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

        // Mirror the event window onto a new currency. Also fills a stored currency that has no
        // window yet (an event that predates per-currency dates), rather than leaving it blank --
        // blank dates reject every claim, and the admin can still overwrite what they see here.
        EventWindow seed = window == null ? EventWindow.EMPTY : window;
        claimStart.setValue(toLocalDateTime(
            source.getClaimStartDate() != null ? source.getClaimStartDate() : seed.start(), displayZone));
        claimEnd.setValue(toLocalDateTime(
            source.getClaimEndDate() != null ? source.getClaimEndDate() : seed.end(), displayZone));

        // Regions spans the full width (it holds a nine-country list for EUR), which also pushes the
        // claim window onto a row of its own: start and end side by side, "apply to all" beside the
        // end date. Aligned to the bottom of the row so the checkbox sits on the input line rather
        // than against the field's label.
        HorizontalLayout claimEndAndApply = new HorizontalLayout(claimEnd, applyToAll);
        claimEndAndApply.setAlignItems(FlexComponent.Alignment.END);
        claimEndAndApply.setWidthFull();

        FormLayout form = new FormLayout(code, productId, prizeValue, culture, regions);
        form.setColspan(regions, 2);
        form.add(claimStart, claimEndAndApply);
        add(form);

        Button save = new Button("Save", e -> {
            String c = code.getValue();
            if (c == null || c.isBlank()) {
                Notification.show("Currency code is required");
                return;
            }
            // A blank value would be stored as null and sent to eGifter as a card with no face value.
            if (prizeValue.getValue() == null) {
                prizeValue.setInvalid(true);
                prizeValue.setErrorMessage("Prize value is required");
                Notification.show("Prize value is required");
                return;
            }
            LocalDateTime start = claimStart.getValue();
            LocalDateTime end = claimEnd.getValue();
            if (start != null && end != null && !end.isAfter(start)) {
                Notification.show("Prize claim end must be after the start");
                return;
            }
            CurrencyDetails out = new CurrencyDetails();
            out.seteGifterProductId(emptyToNull(productId.getValue()));
            out.setPrizeValue(prizeValue.getValue());
            out.setCulture(emptyToNull(culture.getValue()));
            out.setRegions(parseRegions(regions.getValue()));
            out.setClaimStartDate(toInstant(start, displayZone));
            out.setClaimEndDate(toInstant(end, displayZone));
            onSave.onSave(c.trim().toUpperCase(), out, applyToAll.getValue());
            close();
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> close());
        getFooter().add(cancel, save);
    }

    /** The event's start/end dates — what a new currency's claim window is seeded from. */
    public record EventWindow(Instant start, Instant end) {
        public static final EventWindow EMPTY = new EventWindow(null, null);
    }

    // Wall-clock in the event's zone <-> UTC instant, matching how EventsTab stores the event dates.
    private static LocalDateTime toLocalDateTime(Instant instant, ZoneId zone) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, zoneOrUtc(zone));
    }

    private static Instant toInstant(LocalDateTime ldt, ZoneId zone) {
        return ldt == null ? null : ldt.atZone(zoneOrUtc(zone)).toInstant();
    }

    private static ZoneId zoneOrUtc(ZoneId zone) {
        return zone == null ? ZoneOffset.UTC : zone;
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
