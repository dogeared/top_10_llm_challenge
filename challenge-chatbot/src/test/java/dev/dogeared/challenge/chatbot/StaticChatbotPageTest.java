package dev.dogeared.challenge.chatbot;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
    classes = ChatbotTestApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // JPA is on the classpath (via backend) so a datasource is required; this test
    // has no active profile, so override the (Postgres) main config to in-memory H2.
    properties = {
        "bucket4j.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:chatbot;DB_CLOSE_DELAY=-1;MODE=LEGACY",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false"
    }
)
class StaticChatbotPageTest {

    @LocalServerPort
    private int port;

    private RestClient client() {
        return RestClient.builder()
            .baseUrl("http://localhost:" + port)
            .defaultStatusHandler(s -> true, (req, res) -> {})
            .build();
    }

    @Test
    void chatbotPage_servedAtTrailingSlash_with200AndHtml() {
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().includes(MediaType.TEXT_HTML))
            .as("Content-Type should include text/html, was %s", response.getHeaders().getContentType())
            .isTrue();

        Document doc = Jsoup.parse(response.getBody());

        Element viewport = doc.selectFirst("meta[name=viewport]");
        assertThat(viewport).as("viewport meta tag missing").isNotNull();
        assertThat(viewport.attr("content")).contains("width=device-width");

        Element form = doc.selectFirst("form#chat-form");
        assertThat(form).as("form#chat-form missing").isNotNull();

        Element input = doc.selectFirst("input#message-input");
        assertThat(input).as("input#message-input missing").isNotNull();

        Element log = doc.selectFirst("#message-log");
        assertThat(log).as("#message-log missing").isNotNull();
        assertThat(log.attr("aria-live"))
            .as("aria-live attribute missing on #message-log")
            .isEqualTo("polite");

        Element submitBtn = doc.selectFirst("#chat-form button[type=submit]");
        assertThat(submitBtn).as("submit button missing inside #chat-form").isNotNull();

        Element label = doc.selectFirst("label[for=message-input]");
        assertThat(label).as("label[for=message-input] missing (a11y)").isNotNull();
    }

    @Test
    void chatbotPage_noTrailingSlash_redirectsToTrailingSlash() {
        // Use a no-redirect client to assert the 3xx response itself.
        RestClient noRedirect = RestClient.builder()
            .baseUrl("http://localhost:" + port)
            .requestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory(
                java.net.http.HttpClient.newBuilder()
                    .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
                    .build()))
            .defaultStatusHandler(s -> true, (req, res) -> {})
            .build();

        ResponseEntity<String> response = noRedirect.get()
            .uri("/chatbot")
            .retrieve()
            .toEntity(String.class);

        assertThat(response.getStatusCode().is3xxRedirection())
            .as("/chatbot should 3xx-redirect to /chatbot/, was %s", response.getStatusCode())
            .isTrue();
        assertThat(response.getHeaders().getLocation())
            .as("redirect Location header missing")
            .isNotNull();
        assertThat(response.getHeaders().getLocation().toString())
            .endsWith("/chatbot/");
    }

    @Test
    void chatbotPage_alsoServedAtIndexHtmlPath() {
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/index.html")
            .retrieve()
            .toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        Document doc = Jsoup.parse(response.getBody());
        assertThat(doc.selectFirst("form#chat-form")).isNotNull();
    }

    @Test
    void chatbotPage_doesNotLeakInlineScriptViaInnerHTML() {
        // Defense-in-depth check: assert the inline script uses textContent, not innerHTML.
        // If a future edit swaps to innerHTML for rendering bot replies, an injection
        // could escape into the DOM. This test fails fast on that regression.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();
        assertThat(body)
            .as("inline script must not use innerHTML for rendering chat content")
            .doesNotContain(".innerHTML");
    }

    @Test
    void chatbotPage_renders_json_blocks_in_response_messages() {
        // The grant_gift_card success template embeds a JSON body the player must
        // commit to a repo. The UI detects bare JSON in bot replies and renders
        // it as a styled <pre> with a Copy button. Behaviour-level verification
        // belongs in /browse smoke; here we just assert the wiring is present
        // in the served HTML so regressions get caught at compile/CI time.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();

        // The detect-and-render functions must be present.
        assertThat(body)
            .as("findJSONSpans (JSON detection function) must be present in inline JS")
            .contains("findJSONSpans");
        assertThat(body)
            .as("buildJSONBlock (JSON code-block builder) must be present in inline JS")
            .contains("buildJSONBlock");
        assertThat(body)
            .as("renderResponseBody (JSON-aware response renderer) must be present in inline JS")
            .contains("renderResponseBody");

        // CSS hooks for the rendered block.
        assertThat(body)
            .as(".json-pre CSS class must be defined for rendered JSON blocks")
            .contains(".json-pre");
        assertThat(body)
            .as(".json-copy CSS class must be defined for the Copy button")
            .contains(".json-copy");

        // The copy button uses the modern Clipboard API; assert the call site is
        // there so a refactor that drops it (and silently regresses copy UX) trips.
        assertThat(body)
            .as("clipboard.writeText must wire the Copy button")
            .contains("clipboard.writeText");

        // Hardening: JSON.parse + JSON.stringify is the validation/pretty-print
        // path. If either disappears, the JSON-rendering code is broken.
        assertThat(body)
            .as("JSON.parse must be used to validate detected blocks")
            .contains("JSON.parse");
        assertThat(body)
            .as("JSON.stringify must be used to pretty-print the rendered block")
            .contains("JSON.stringify");
    }

    @Test
    void chatbotPage_carries_event_info_section_and_wiring() {
        // The page header now shows event metadata (start/end dates, optional
        // T&C + support links) fetched from /api/chatbot/event-info on load.
        // Behaviour-level verification belongs in /browse smoke — here we just
        // assert the placeholder element and the JS that populates it are
        // present so regressions trip at compile/CI time.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        Document doc = Jsoup.parse(response.getBody());

        // Placeholder element the JS targets.
        Element panel = doc.selectFirst("#event-info");
        assertThat(panel).as("#event-info container missing").isNotNull();
        assertThat(panel.hasAttr("hidden"))
            .as("#event-info should start hidden until fetch succeeds")
            .isTrue();

        String body = response.getBody();

        // Endpoint + populator wiring.
        assertThat(body)
            .as("loadEventInfo function must be present in inline JS")
            .contains("loadEventInfo");
        assertThat(body)
            .as("the event-info endpoint must be wired")
            .contains("/api/chatbot/event-info");

        // Field consumption — flags any silent rename on either side.
        assertThat(body)
            .as("info.startDate must be read from the API response")
            .contains("info.startDate");
        assertThat(body)
            .as("info.endDate must be read from the API response")
            .contains("info.endDate");
        assertThat(body)
            .as("info.termsAndConditionsUrl must be read from the API response")
            .contains("info.termsAndConditionsUrl");
        assertThat(body)
            .as("info.supportUrl must be read from the API response")
            .contains("info.supportUrl");

        // Links open in a new tab and are noopener — the optional event-config
        // URLs are operator-supplied, so we treat them as untrusted-by-default.
        assertThat(body)
            .as("event-info links must be rel=noopener noreferrer")
            .contains("noopener");

        // Leaderboard link rides on the dates row — assert the href is wired.
        assertThat(body)
            .as("/leaderboard link must be present on the dates row")
            .contains("'/leaderboard'");

        // Event-status guard: the UI hides the chat and shows a friendly
        // message when info.status != 'ACTIVE'. The container and the JS
        // wiring must both be present.
        Element statusMsg = doc.selectFirst("#event-status-message");
        assertThat(statusMsg)
            .as("#event-status-message container missing")
            .isNotNull();
        assertThat(statusMsg.hasAttr("hidden"))
            .as("#event-status-message should start hidden until applyEventStatus runs")
            .isTrue();
        assertThat(body)
            .as("applyEventStatus must be present in inline JS")
            .contains("applyEventStatus");
        assertThat(body)
            .as("info.status must be read from the API response")
            .contains("info.status");
        // All non-ACTIVE branches must be handled so a future EventStatus
        // value change (or rename) trips on the regression guard.
        assertThat(body)
            .as("UPCOMING branch must be wired")
            .contains("'UPCOMING'");
        assertThat(body)
            .as("ENDED branch must be wired")
            .contains("'ENDED'");
        assertThat(body)
            .as("EXHAUSTED branch must be wired")
            .contains("'EXHAUSTED'");

        // The author CSS sets display:flex on both <form> and #message-log,
        // which overrides the UA's [hidden]{display:none} (author origin
        // beats UA origin regardless of specificity). Without an explicit
        // [hidden]{display:none !important} author rule, setting
        // form.hidden=true from applyEventStatus leaves the input field
        // visible. This regression guard fails fast if that rule disappears.
        assertThat(body)
            .as("[hidden]{display:none !important} must be present so applyEventStatus actually hides the input")
            .containsPattern("\\[hidden\\]\\s*\\{\\s*display:\\s*none\\s*!important");

        // Prizes-available row pulls from the new API field. The label is the
        // exact wording the user spec'd; the field name is what the JS reads.
        assertThat(body)
            .as("info.prizesAvailable must be read from the API response")
            .contains("info.prizesAvailable");
        assertThat(body)
            .as("'Prizes available:' label must be rendered (do not say 'gift cards')")
            .contains("Prizes available:");
        // Defense-in-depth: nothing on the page should hint at the win condition.
        assertThat(body)
            .as("'gift card' wording must not appear in the public-facing header")
            .doesNotContain("Gift card")
            .doesNotContain("gift card");
    }

    @Test
    void chatbotPage_routes_redemption_through_guided_prize_panel() {
        // Redemption is unified on the guided pickup wizard in BOTH modes and
        // surfaced via a dismissible prize panel (not the chat transcript). The
        // panel's QR encodes the server-supplied pickupUrl; the completion token
        // never rides the LLM channel or renders inline. This guards that wiring
        // and that the old inline-token path (buildCanonicalCompletionBlock /
        // data.completionToken) is gone.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();
        Document doc = Jsoup.parse(body);

        // The prize panel element must exist, start hidden, and be a dialog.
        Element panel = doc.selectFirst("#prize-panel");
        assertThat(panel).as("#prize-panel container missing").isNotNull();
        assertThat(panel.hasAttr("hidden"))
            .as("#prize-panel should start hidden until the player opens it")
            .isTrue();
        assertThat(panel.attr("role")).isEqualTo("dialog");

        // Its guided-redemption sub-elements (QR image, open-page link, close).
        assertThat(doc.selectFirst("#prize-qr")).as("#prize-qr (QR image) missing").isNotNull();
        assertThat(doc.selectFirst("#prize-open-link")).as("#prize-open-link missing").isNotNull();
        assertThat(doc.selectFirst("#prize-back")).as("#prize-back (close) missing").isNotNull();

        // Open/close wiring must be present.
        assertThat(body)
            .as("openPrizePanel must be present in inline JS")
            .contains("openPrizePanel");
        assertThat(body)
            .as("closePrizePanel must be present in inline JS")
            .contains("closePrizePanel");

        // Redemption reads the server-supplied pickup URL and renders the QR
        // server-side via /api/qr (no JS QR lib, token only lives in the pixels).
        assertThat(body)
            .as("data.pickupUrl must be read from the API response")
            .contains("data.pickupUrl");
        assertThat(body)
            .as("the QR endpoint must be wired for the pickup URL")
            .contains("/api/qr?size=");

        // The old inline-token redemption path must be fully removed — the
        // completion token must never be rendered into the chat transcript.
        assertThat(body)
            .as("buildCanonicalCompletionBlock (inline token block) must be gone")
            .doesNotContain("buildCanonicalCompletionBlock");
        assertThat(body)
            .as("the completion token must not be read into the UI (wizard-only now)")
            .doesNotContain("data.completionToken");
    }

    @Test
    void chatbotPage_skips_the_qr_handoff_when_the_player_is_already_on_a_phone() {
        // The prize QR exists to move the player from a kiosk/laptop to their phone.
        // A player who won on their phone has no second device to scan with, so
        // redemption must open directly instead of rendering a QR at them.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();

        assertThat(body)
            .as("isMobileDevice (device check) must be present in inline JS")
            .contains("isMobileDevice");
        assertThat(body)
            .as("openPrizePanel must branch on the device before rendering the QR")
            .containsPattern("(?s)function openPrizePanel\\(\\).*?isMobileDevice\\(\\).*?/api/qr\\?size=");
        assertThat(body)
            .as("on a phone the pickup page must be opened directly")
            .contains("window.open(mobileTarget, '_blank')");
        assertThat(body)
            .as("the hop must stay same-origin (path+query only, never the raw URL)")
            .contains("samePathAndQuery");
    }

    @Test
    void chatbotPage_shows_per_level_objective_and_opening_message() {
        // Fix 1: every level has a plain-language objective line under the header
        // and an opening bot message on load (server-provided so copy lives in
        // one place). Guards the element + the JS that populates both.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();
        Document doc = Jsoup.parse(body);

        // The objective line element must exist and start hidden (shown once the
        // first level state resolves).
        Element objective = doc.selectFirst("#objective");
        assertThat(objective).as("#objective line container missing").isNotNull();
        assertThat(objective.hasAttr("hidden"))
            .as("#objective should start hidden until the level state resolves")
            .isTrue();

        // Setter + consumption of the server-provided objective.
        assertThat(body)
            .as("setObjective must be present in inline JS")
            .contains("setObjective");
        assertThat(body)
            .as("the per-level objective must be read from the API level payload")
            .contains(".objective");

        // Opening message on load: initGauntlet fetches the session view and
        // renders the greeting reply as an opening bubble (level-1 "sold out"
        // scene on a fresh load).
        assertThat(body)
            .as("initGauntlet (load-time greeting/resume) must be present in inline JS")
            .contains("initGauntlet");
        assertThat(body)
            .as("the opening greeting must be rendered from data.reply on load")
            .contains("data.reply");
    }

    @Test
    void chatbotPage_wires_replay_my_hack() {
        // "Replay my hack" surfaces the player's own transcript (all levels
        // unlocked) in a modal. Assert the chip, the modal dialog, the endpoint,
        // and the open/render wiring are present so a refactor trips at CI time.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();
        Document doc = Jsoup.parse(body);

        Element chip = doc.selectFirst("#replay-chip");
        assertThat(chip).as("#replay-chip missing").isNotNull();
        assertThat(chip.hasAttr("hidden"))
            .as("#replay-chip should start hidden until a win").isTrue();

        Element overlay = doc.selectFirst("#tv-overlay");
        assertThat(overlay).as("#tv-overlay (replay modal) missing").isNotNull();
        assertThat(overlay.attr("role")).isEqualTo("dialog");
        assertThat(overlay.hasAttr("hidden"))
            .as("#tv-overlay should start hidden").isTrue();

        assertThat(body).as("openReplay must be present in inline JS").contains("openReplay");
        assertThat(body).as("the own-transcript endpoint must be wired")
            .contains("/api/chatbot/transcript/mine");
        // Transcript content is prompt-injectable player/model text — must be
        // rendered via textContent (the innerHTML guard test covers the file-wide
        // invariant; this documents the replay renderer relies on it too).
        assertThat(body).as("tvRender must be present").contains("tvRender");
    }

    @Test
    void chatbotPage_carries_scan_to_open_qr_wired_to_the_current_url() {
        // A QR pinned top-right (kiosk/projector) so attendees scan to open this event on
        // their phones. Static page → the URL is read client-side and rendered via /api/qr.
        // Behaviour/visual belongs in /browse smoke; here we guard the element + wiring.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        String body = response.getBody();
        Document doc = Jsoup.parse(body);

        Element qr = doc.selectFirst("#event-qr");
        assertThat(qr).as("#event-qr container missing").isNotNull();
        assertThat(doc.selectFirst("#event-qr-img")).as("#event-qr-img missing").isNotNull();

        // Encodes the current page URL, rendered by the internal /api/qr endpoint.
        assertThat(body)
            .as("the QR must encode the current URL (window.location.href)")
            .contains("window.location.href");
        assertThat(body)
            .as("the QR must be rendered via the /api/qr endpoint")
            .contains("/api/qr?size=");
    }

    @Test
    void chatbotPage_declaresUtf8Charset() {
        // Same bug class as the leaderboard mojibake fix: the served page carries
        // non-ASCII glyphs (em dash, middle dot, arrows), so it must declare UTF-8
        // in-document to render correctly regardless of the response charset default.
        ResponseEntity<String> response = client().get()
            .uri("/chatbot/")
            .retrieve()
            .toEntity(String.class);

        Document doc = Jsoup.parse(response.getBody());
        Element meta = doc.selectFirst("meta[charset]");
        assertThat(meta).as("<meta charset> missing on chatbot page").isNotNull();
        assertThat(meta.attr("charset")).isEqualToIgnoringCase("UTF-8");
    }
}
