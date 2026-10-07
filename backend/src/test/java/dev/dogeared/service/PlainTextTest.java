package dev.dogeared.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlainTextTest {

    @Test
    void stripsMarkupAndControlCharacters() {
        assertThat(PlainText.safe("<script>alert('x')</script>\n\"hi\""))
            .isEqualTo("scriptalert(x)/scripthi");
    }

    @Test
    void leavesUrlsAndTokensIntact() {
        String link = "https://example.com/claim?id=abc&token=a.b-c_d%20e";
        assertThat(PlainText.safe(link)).isEqualTo(link);
    }

    @Test
    void nullBecomesEmpty() {
        assertThat(PlainText.safe(null)).isEmpty();
    }
}
