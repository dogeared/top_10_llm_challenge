package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.dom.Element;
import dev.dogeared.model.PrizeBalance;
import dev.dogeared.service.EGifterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrizeBalancesTabTest {

    private EGifterService eGifterService;

    @BeforeEach
    void setUp() {
        eGifterService = mock(EGifterService.class);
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

    @SuppressWarnings("unchecked")
    private static List<PrizeBalance> rows(PrizeBalancesTab tab) {
        Grid<PrizeBalance> grid = findAll(tab, Grid.class).getFirst();
        return grid.getListDataView().getItems().toList();
    }

    @Test
    void doesNotCallEGifterUntilLoaded() {
        new PrizeBalancesTab(eGifterService);

        verify(eGifterService, times(0)).getPrizeBalances();
    }

    @Test
    void loadIfNeeded_fetchesOnlyOnce() {
        when(eGifterService.getPrizeBalances()).thenReturn(List.of(PrizeBalance.of("USD", 100.0, 0.0)));
        PrizeBalancesTab tab = new PrizeBalancesTab(eGifterService);

        tab.loadIfNeeded();
        tab.loadIfNeeded();

        verify(eGifterService, times(1)).getPrizeBalances();
        assertThat(rows(tab)).extracting(PrizeBalance::currencyCode).containsExactly("USD");
    }

    @Test
    void refreshButton_refetches() {
        when(eGifterService.getPrizeBalances()).thenReturn(List.of());
        PrizeBalancesTab tab = new PrizeBalancesTab(eGifterService);
        tab.loadIfNeeded();

        findAll(tab, Button.class).stream()
            .filter(b -> "Refresh".equals(b.getText())).findFirst().orElseThrow().click();

        verify(eGifterService, times(2)).getPrizeBalances();
    }

    @Test
    void serviceFailure_showsAnEmptyGridInsteadOfThrowing() {
        when(eGifterService.getPrizeBalances()).thenThrow(new RuntimeException("boom"));
        PrizeBalancesTab tab = new PrizeBalancesTab(eGifterService);

        tab.refresh();

        assertThat(rows(tab)).isEmpty();
    }

    @Test
    void amount_formatsInTheRowsCurrency() {
        PrizeBalance usd = PrizeBalance.of("USD", 15250.0, 750.0);
        PrizeBalance eur = PrizeBalance.of("EUR", 1234.5, 0.0);

        assertThat(PrizeBalancesTab.amount(usd, usd.available())).isEqualTo("$15,250.00");
        assertThat(PrizeBalancesTab.amount(eur, eur.available())).contains("1,234.50").contains("€");
    }

    @Test
    void amount_isUnavailableForFailedRowsAndMissingValues() {
        PrizeBalance failed = PrizeBalance.failed("INR", "Lookup failed");
        PrizeBalance missing = PrizeBalance.of("USD", null, null);

        assertThat(PrizeBalancesTab.amount(failed, failed.available())).isEqualTo("unavailable");
        assertThat(PrizeBalancesTab.amount(missing, missing.pending())).isEqualTo("unavailable");
    }

    @Test
    void amount_toleratesAnUnknownCurrencyCode() {
        PrizeBalance odd = PrizeBalance.of("???", 5.0, 0.0);

        assertThat(PrizeBalancesTab.amount(odd, odd.available())).contains("5.00");
    }
}
