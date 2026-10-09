package dev.dogeared.service;

/**
 * Values merged into the text/plain proof and claim templates. The responses are never HTML, but
 * the values originate from request data and third-party APIs, so markup characters are stripped
 * rather than trusting every future consumer (a terminal, a browser tab, a proxy that sniffs
 * content) to treat the body as inert. Stripped, not escaped: escaping would corrupt URLs.
 */
public final class PlainText {

    private PlainText() {}

    /** Removes {@code < > " '} and control characters; null becomes an empty string. */
    public static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[<>\"'\\p{Cntrl}]", "");
    }
}
