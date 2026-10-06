package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import dev.dogeared.model.PrizeBalance;
import dev.dogeared.service.EGifterService;

import java.text.NumberFormat;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

/**
 * Prize balances tab: the eGifter funds left in each currency we can buy prizes in.
 *
 * <p>Answers "will the prizes for tomorrow's event actually go out?" before the event, not when a
 * claim fails. Balances are fetched on demand ({@link #refresh()}) rather than in the constructor:
 * the lookup is eight remote calls, and AdminView builds every tab up front, so loading here would
 * slow the whole console for admins who never open this tab.
 */
public class PrizeBalancesTab extends VerticalLayout {

    static final String UNAVAILABLE = "unavailable";

    private final EGifterService eGifterService;
    private final Grid<PrizeBalance> grid = new Grid<>(PrizeBalance.class, false);
    private boolean loaded;

    public PrizeBalancesTab(EGifterService eGifterService) {
        this.eGifterService = eGifterService;
        setSizeFull();
        setPadding(true);

        grid.addColumn(PrizeBalance::currencyCode).setHeader("Currency").setAutoWidth(true);
        grid.addColumn(b -> amount(b, b.available())).setHeader("Available").setAutoWidth(true);
        grid.addColumn(b -> amount(b, b.pending())).setHeader("Pending").setAutoWidth(true);
        grid.addColumn(b -> b.isFailed() ? b.error() : "").setHeader("Status").setAutoWidth(true).setFlexGrow(1);

        Button refresh = new Button("Refresh", e -> refresh());

        add(new Paragraph("eGifter funds available for prizes, per currency."), refresh, grid);
        expand(grid);
    }

    /** Loads on the first call only; the tab-selected hook uses this so re-visits don't re-hit eGifter. */
    public void loadIfNeeded() {
        if (!loaded) {
            refresh();
        }
    }

    public void refresh() {
        loaded = true;
        grid.setItems(fetch());
    }

    private List<PrizeBalance> fetch() {
        try {
            return eGifterService.getPrizeBalances();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    static String amount(PrizeBalance balance, Double value) {
        if (balance.isFailed() || value == null) {
            return UNAVAILABLE;
        }
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.US);
        try {
            format.setCurrency(Currency.getInstance(balance.currencyCode()));
        } catch (IllegalArgumentException e) {
            // Unknown ISO code: keep the number readable rather than dropping the row.
        }
        return format.format(value);
    }
}
