package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.BuildInfoService.BuildInfo;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * What's running, under the events list: version, commit, release time, Heroku release.
 *
 * <p>Answers "is the fix I just shipped actually live?" without an SSH session or a Heroku dashboard
 * tab — the question that comes up mid-event, when the answer needs to take seconds.
 *
 * <p>Every value can be missing (see {@link BuildInfoService}), and a missing value is rendered as
 * "unknown" rather than by dropping the row: a pane that silently omits the commit looks the same as
 * one whose commit is fine.
 */
public class BuildInfoPane extends VerticalLayout {

    /** UTC, spelled out: a release timestamp read in the wrong zone is worse than no timestamp. */
    static final DateTimeFormatter TIMESTAMP =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    static final String UNKNOWN = "unknown";

    public BuildInfoPane(BuildInfoService buildInfoService) {
        BuildInfo info = buildInfoService.buildInfo();

        setPadding(false);
        setSpacing(false);
        setWidth("260px");   // matches the events grid above it
        getStyle().set("padding-top", "var(--lumo-space-m)");

        H4 heading = new H4("Build info");
        heading.getStyle().set("margin", "0 0 var(--lumo-space-xs) 0");
        add(heading);

        add(row("Version", link(info.version(), info.versionUrl())));
        add(row("Commit", link(info.shortCommitId(), info.commitUrl())));
        add(row(info.releasedAtIsBuildTime() ? "Built" : "Released", timestamp(info.releasedAt())));
        add(row("Heroku release", value(info.herokuRelease())));

        if (info.herokuRelease() == null) {
            // Absent both locally and on a Heroku app without the lab enabled — say which, so nobody
            // goes looking for a bug in the pane.
            Div hint = new Div("Heroku release needs `heroku labs:enable runtime-dyno-metadata`");
            hint.getStyle()
                .set("color", "var(--lumo-secondary-text-color)")
                .set("font-size", "var(--lumo-font-size-xxs)")
                .set("padding-top", "var(--lumo-space-xs)");
            add(hint);
        }
    }

    /**
     * One label/value line, kept compact enough to sit under the grid without scrolling.
     *
     * <p>A Div, not a Span: as an inline element the four rows reflow into a single paragraph
     * ("Version: 4.8.0Commit: …") wherever the parent isn't laying children out as a flex column.
     * A block-level row reads correctly regardless of what encloses it.
     */
    private static Component row(String label, Component value) {
        Span name = new Span(label + ": ");
        name.getStyle().set("color", "var(--lumo-secondary-text-color)");
        Div line = new Div(name, value);
        line.getStyle().set("font-size", "var(--lumo-font-size-s)");
        return line;
    }

    /** A link when there's both a value and somewhere to point it; plain text otherwise. */
    private static Component link(String text, String href) {
        if (text == null) {
            return value(null);
        }
        if (href == null) {
            return value(text);
        }
        Anchor anchor = new Anchor(href, text);
        anchor.setTarget("_blank");
        anchor.getElement().setAttribute("rel", "noopener noreferrer");
        return anchor;
    }

    private static Component value(String text) {
        Span span = new Span(text == null ? UNKNOWN : text);
        if (text == null) {
            span.getStyle().set("color", "var(--lumo-disabled-text-color)");
        }
        return span;
    }

    private static Component timestamp(Instant instant) {
        return value(instant == null ? null : TIMESTAMP.format(instant));
    }
}
