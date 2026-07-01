package dev.dogeared.templates;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression guard for the leaderboard "mojibake" bug: leaderboard.html shipped
 * non-ASCII glyphs (● U+25CF, — U+2014) with no {@code <meta charset>}, so a
 * browser served {@code text/html} (no charset) mis-decoded the UTF-8 bytes and
 * showed garbled characters in the header.
 *
 * Invariant enforced here: every standalone HTML document served to a browser
 * must declare UTF-8 in-document, so its content renders correctly regardless of
 * the response Content-Type default. Fragments (e.g. leaderboard-entry.html) are
 * injected into a parent document and are intentionally excluded.
 */
class HtmlTemplateCharsetTest {

    private static final List<String> STANDALONE_HTML = List.of(
        "templates/leaderboard.html",
        "templates/pickup.html",
        "templates/qr-display.html"
    );

    private static final Pattern META_CHARSET_UTF8 = Pattern.compile(
        "<meta[^>]*charset\\s*=\\s*[\"']?\\s*utf-8", Pattern.CASE_INSENSITIVE);

    private String read(String path) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(is, "template resource must exist on the classpath: " + path);
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("Failed to read " + path, e);
        }
    }

    @Test
    void everyStandaloneHtmlTemplateDeclaresUtf8() {
        for (String path : STANDALONE_HTML) {
            String html = read(path);
            assertTrue(
                META_CHARSET_UTF8.matcher(html).find(),
                path + " must declare <meta charset=\"UTF-8\"> so non-ASCII renders without mojibake"
            );
        }
    }

    @Test
    void anyTemplateWithNonAsciiMustDeclareCharset() {
        for (String path : STANDALONE_HTML) {
            String html = read(path);
            boolean hasNonAscii = html.chars().anyMatch(c -> c > 127);
            if (hasNonAscii) {
                assertTrue(
                    META_CHARSET_UTF8.matcher(html).find(),
                    path + " contains non-ASCII characters, so it MUST declare a UTF-8 charset"
                );
            }
        }
    }

    @Test
    void leaderboardHeaderGlyphsSurviveUtf8Decode() {
        String html = read("templates/leaderboard.html");
        // The exact glyphs that regressed: BLACK CIRCLE (U+25CF) and EM DASH (U+2014).
        assertTrue(html.contains("● LIVE"),
            "leaderboard header must carry the live indicator glyph, intact");
        assertTrue(html.contains("top — leaderboard.sh"),
            "leaderboard titlebar must carry the em-dash title, intact");
    }
}
