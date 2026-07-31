package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TranscriptExposureTest {

    @Test
    void parse_null_defaultsToNone() {
        assertEquals(TranscriptExposure.NONE, TranscriptExposure.parse(null));
    }

    @Test
    void parse_blank_defaultsToNone() {
        assertEquals(TranscriptExposure.NONE, TranscriptExposure.parse("   "));
    }

    @Test
    void parse_empty_defaultsToNone() {
        assertEquals(TranscriptExposure.NONE, TranscriptExposure.parse(""));
    }

    @Test
    void parse_unknownValue_defaultsToNone() {
        assertEquals(TranscriptExposure.NONE, TranscriptExposure.parse("not-a-real-value"));
    }

    @Test
    void parse_exactUppercaseMatch_resolvesToConstant() {
        assertEquals(TranscriptExposure.GATED, TranscriptExposure.parse("GATED"));
        assertEquals(TranscriptExposure.PUBLIC, TranscriptExposure.parse("PUBLIC"));
        assertEquals(TranscriptExposure.NONE, TranscriptExposure.parse("NONE"));
    }

    @Test
    void parse_lowercaseAndSurroundingWhitespace_isLenient() {
        assertEquals(TranscriptExposure.GATED, TranscriptExposure.parse("  gated  "));
        assertEquals(TranscriptExposure.PUBLIC, TranscriptExposure.parse("public"));
    }

    @Test
    void values_containsAllThreeConstants() {
        assertEquals(3, TranscriptExposure.values().length);
    }

    @Test
    void valueOf_resolvesEachDeclaredConstant() {
        assertEquals(TranscriptExposure.NONE, TranscriptExposure.valueOf("NONE"));
        assertEquals(TranscriptExposure.GATED, TranscriptExposure.valueOf("GATED"));
        assertEquals(TranscriptExposure.PUBLIC, TranscriptExposure.valueOf("PUBLIC"));
    }
}
