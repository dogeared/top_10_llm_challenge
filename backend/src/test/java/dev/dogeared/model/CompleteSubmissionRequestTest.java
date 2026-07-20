package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompleteSubmissionRequestTest {

    @Test
    void no_args_constructor_leaves_field_null() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        assertNull(request.getVerifyUrl());
    }

    @Test
    void all_args_constructor_populates_field() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest("https://github.com/u/r/file");
        assertEquals("https://github.com/u/r/file", request.getVerifyUrl());
    }

    @Test
    void setter_updates_field() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://github.com/u/r/other");
        assertEquals("https://github.com/u/r/other", request.getVerifyUrl());
    }
}
