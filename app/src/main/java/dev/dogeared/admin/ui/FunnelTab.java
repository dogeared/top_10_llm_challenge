package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import dev.dogeared.model.PrizeFunnel;
import dev.dogeared.service.EventService;
import dev.dogeared.service.PrizeFunnelService;

/**
 * Funnel tab: solved the challenge -> submitted proof (claimed) -> gift card ordered, per event,
 * with the GitHub/GitLab account behind each proof.
 *
 * <p>Loaded only when an event is picked or Refresh is pressed: it scans Redis, and AdminView builds
 * every tab up front. "Ordered" means our eGifter order was placed; we don't learn whether the
 * recipient opened the link.
 */
public class FunnelTab extends VerticalLayout {

    static final String SOLVED_UNAVAILABLE = "n/a (transcript capture off)";
    static final String LEGEND =
        "Each percentage is the share of the previous step that reached this one: proof submitted is out of "
        + "solved, gift card ordered is out of proof submitted (people who submitted proof and then placed "
        + "their eGifter order). Solved comes from chat transcripts, so it is n/a for events with capture off.";

    private final EventService eventService;
    private final PrizeFunnelService funnelService;
    private final ComboBox<String> event = new ComboBox<>("Event");
    private final Anchor download = new Anchor();
    private final Paragraph summary = new Paragraph();
    private final Grid<PrizeFunnel.Player> grid = new Grid<>(PrizeFunnel.Player.class, false);

    public FunnelTab(EventService eventService, PrizeFunnelService funnelService) {
        this.eventService = eventService;
        this.funnelService = funnelService;
        setSizeFull();
        setPadding(true);

        event.addValueChangeListener(e -> refresh());
        Button refresh = new Button("Refresh", e -> refresh());
        Button exportButton = new Button("Download CSV");
        download.add(exportButton);
        download.getElement().setAttribute("download", true);
        download.setVisible(false);
        HorizontalLayout controls = new HorizontalLayout(event, refresh, download);
        controls.setDefaultVerticalComponentAlignment(Alignment.END);

        grid.addColumn(PrizeFunnel.Player::provider).setHeader("SCM").setAutoWidth(true);
        grid.addColumn(p -> p.username() == null ? "" : p.username()).setHeader("Account").setAutoWidth(true);
        grid.addColumn(p -> nullToEmpty(p.proofAt())).setHeader("Proof submitted").setAutoWidth(true);
        grid.addColumn(p -> nullToEmpty(p.currency())).setHeader("Currency").setAutoWidth(true);
        grid.addColumn(p -> p.ordered() ? "Ordered" : "Not ordered").setHeader("Gift card").setAutoWidth(true);
        grid.addColumn(p -> nullToEmpty(p.orderId())).setHeader("eGifter order").setAutoWidth(true);
        grid.addColumn(p -> nullToEmpty(p.poNumber())).setHeader("PO number").setAutoWidth(true).setFlexGrow(1);

        Paragraph legend = new Paragraph(LEGEND);
        legend.getStyle().set("color", "var(--lumo-secondary-text-color)").set("font-size", "var(--lumo-font-size-s)");

        add(controls, summary, legend, grid);
        expand(grid);
    }

    /** Refreshes the event list; the selection is kept when that event still exists. */
    public void loadEvents() {
        String selected = event.getValue();
        var names = eventService.listEventNames();
        event.setItems(names);
        if (selected != null && names.contains(selected)) {
            event.setValue(selected);
        }
    }

    public void refresh() {
        String name = event.getValue();
        download.setVisible(name != null);
        if (name != null) {
            // Built per request from Redis, not from the grid, so the file is never stale.
            download.setHref(DownloadHandler.fromInputStream(
                e -> {
                    byte[] csv = FunnelCsv.render(funnelService.funnelFor(name));
                    return new DownloadResponse(
                        new java.io.ByteArrayInputStream(csv), FunnelCsv.fileName(name), "text/csv", csv.length);
                }));
        }
        if (name == null) {
            summary.setText("Pick an event.");
            grid.setItems(java.util.List.of());
            return;
        }
        try {
            PrizeFunnel funnel = funnelService.funnelFor(name);
            summary.setText(summarize(funnel));
            grid.setItems(funnel.players());
        } catch (RuntimeException e) {
            summary.setText("Could not load the funnel: " + e.getMessage());
            grid.setItems(java.util.List.of());
        }
    }

    static String summarize(PrizeFunnel f) {
        String solved = f.solved() == null ? SOLVED_UNAVAILABLE : String.valueOf(f.solved());
        return "Solved: " + solved
            + "  →  Proof submitted: " + f.proofSubmitted() + percent(f.proofSubmitted(), f.solved())
            + "  →  Gift card ordered: " + f.giftCardOrdered() + percent(f.giftCardOrdered(), f.proofSubmitted());
    }

    // Conversion from the previous step; omitted when there is no usable denominator.
    private static String percent(int count, Integer previous) {
        if (previous == null || previous == 0) {
            return "";
        }
        return " (" + Math.round(100.0 * count / previous) + "%)";
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
