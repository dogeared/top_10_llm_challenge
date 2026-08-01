package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.dom.Element;
import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.BuildInfoService.BuildInfo;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * BuildInfoPane keeps its fields constructor-local, so these read the rendered element tree — the
 * same approach CurrencyDialogTest and AdministratorsTabTest use.
 */
class BuildInfoPaneTest {

    private static BuildInfoPane paneFor(BuildInfo info) {
        BuildInfoService service = mock(BuildInfoService.class);
        when(service.buildInfo()).thenReturn(info);
        return new BuildInfoPane(service);
    }

    /** Whole-pane text, which is what an admin actually reads. */
    private static String textOf(Component root) {
        StringBuilder text = new StringBuilder();
        collectText(root.getElement(), text);
        return text.toString();
    }

    private static void collectText(Element element, StringBuilder out) {
        if (element.getChildCount() == 0) {
            out.append(element.getText());
        }
        for (int i = 0; i < element.getChildCount(); i++) {
            collectText(element.getChild(i), out);
        }
    }

    private static List<Anchor> anchors(Component root) {
        List<Anchor> found = new ArrayList<>();
        collectAnchors(root.getElement(), found);
        return found;
    }

    private static void collectAnchors(Element element, List<Anchor> found) {
        element.getComponent()
            .filter(Anchor.class::isInstance)
            .map(Anchor.class::cast)
            .ifPresent(found::add);
        element.getChildren().forEach(child -> collectAnchors(child, found));
    }

    @Test
    void showsEveryFieldWithATitle() {
        BuildInfoPane pane = paneFor(BuildInfoFixtures.everything());

        assertThat(textOf(pane)).contains("Build info");
        assertThat(anchors(pane)).isNotEmpty();

        String text = textOf(pane);
        assertThat(text).contains("Version:", BuildInfoFixtures.VERSION);
        assertThat(text).contains("Commit:", BuildInfoFixtures.SHORT_COMMIT);
        assertThat(text).contains("Released:");
        assertThat(text).contains("Heroku release:", BuildInfoFixtures.HEROKU_RELEASE);
    }

    @Test
    void headingIsPresent() {
        BuildInfoPane pane = paneFor(BuildInfoFixtures.everything());

        List<Component> headings = new ArrayList<>();
        collectHeadings(pane.getElement(), headings);
        assertThat(headings).hasSize(1);
        assertThat(headings.getFirst().getElement().getText()).isEqualTo("Build info");
    }

    private static void collectHeadings(Element element, List<Component> found) {
        element.getComponent().filter(H4.class::isInstance).ifPresent(found::add);
        element.getChildren().forEach(child -> collectHeadings(child, found));
    }

    @Test
    void versionAndCommitLinkOutToGitHub_openingInANewTab() {
        BuildInfoPane pane = paneFor(BuildInfoFixtures.everything());

        List<String> hrefs = anchors(pane).stream().map(Anchor::getHref).toList();
        assertThat(hrefs).containsExactly(
            BuildInfoFixtures.REPO + "/releases/tag/" + BuildInfoFixtures.VERSION,
            BuildInfoFixtures.REPO + "/commit/" + BuildInfoFixtures.COMMIT);
        // The console is a working tab mid-event; a link must not navigate away from it.
        assertThat(anchors(pane)).allSatisfy(a -> {
            assertThat(a.getTarget()).hasValue("_blank");
            assertThat(a.getElement().getAttribute("rel")).isEqualTo("noopener noreferrer");
        });
    }

    @Test
    void theCommitLinkUsesTheFullShaButShowsTheShortOne() {
        BuildInfoPane pane = paneFor(BuildInfoFixtures.everything());

        Anchor commit = anchors(pane).get(1);
        assertThat(commit.getHref()).endsWith(BuildInfoFixtures.COMMIT);
        assertThat(commit.getElement().getText()).isEqualTo(BuildInfoFixtures.SHORT_COMMIT);
    }

    @Test
    void theReleaseTimestampIsRenderedInUtc() {
        BuildInfoPane pane = paneFor(BuildInfoFixtures.everything());

        // 18:22:04Z must not be re-rendered in the server's local zone, or a release time read off
        // this pane would be wrong by the offset.
        assertThat(textOf(pane)).contains("2026-07-31 18:22:04 UTC");
    }

    @Test
    void aBuildTimeFallbackIsLabelledBuilt_notReleased() {
        BuildInfo info = new BuildInfo("4.8.0", null, null, null, null,
            Instant.parse("2026-07-30T09:00:00Z"), true, null);

        String text = textOf(paneFor(info));

        assertThat(text).contains("Built:", "2026-07-30 09:00:00 UTC");
        assertThat(text).doesNotContain("Released:");
    }

    @Test
    void missingValuesRenderAsUnknownRatherThanVanishing() {
        String text = textOf(paneFor(BuildInfoFixtures.nothing()));

        // Every row still present: a pane that drops the commit row looks like one that's fine.
        assertThat(text).contains("Version:", "Commit:", "Released:", "Heroku release:");
        assertThat(text).contains(BuildInfoPane.UNKNOWN);
        assertThat(anchors(paneFor(BuildInfoFixtures.nothing()))).isEmpty();
    }

    @Test
    void aValueWithNoLinkIsStillShownAsText() {
        BuildInfo info = new BuildInfo("4.8.0", null, "abc1234def", "abc1234", null,
            null, false, "v9");

        String text = textOf(paneFor(info));

        assertThat(text).contains("4.8.0", "abc1234", "v9");
        assertThat(anchors(paneFor(info))).isEmpty();
    }

    /**
     * Caught by eye, not by an assertion: as inline Spans the four rows reflowed into one paragraph
     * ("Version: 4.8.0Commit: 1a2b3c4Released: …") whenever the parent wasn't laying them out as a
     * flex column. Block-level rows don't depend on what encloses them.
     */
    @Test
    void eachRowIsABlockElement_soTheyDontReflowIntoOneParagraph() {
        BuildInfoPane pane = paneFor(BuildInfoFixtures.everything());

        List<Element> rows = new ArrayList<>();
        for (int i = 0; i < pane.getElement().getChildCount(); i++) {
            Element child = pane.getElement().getChild(i);
            if (!"h4".equals(child.getTag())) {
                rows.add(child);
            }
        }
        assertThat(rows).hasSize(4);
        assertThat(rows).allSatisfy(row -> assertThat(row.getTag()).isEqualTo("div"));
    }

    @Test
    void theDynoMetadataHintOnlyAppearsWhenTheHerokuReleaseIsMissing() {
        assertThat(textOf(paneFor(BuildInfoFixtures.nothing())))
            .contains("runtime-dyno-metadata");
        assertThat(textOf(paneFor(BuildInfoFixtures.everything())))
            .doesNotContain("runtime-dyno-metadata");
    }
}
