package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClaimRecordTest {

    @Test
    void all_args_constructor_populates_every_field() {
        ClaimRecord r = new ClaimRecord(
            "claim-1", "2026-05-07T00:00:00Z", "tok-1", "USD", "https://github.com/u/r/file"
        );
        assertEquals("claim-1", r.getClaimId());
        assertEquals("2026-05-07T00:00:00Z", r.getTimestamp());
        assertEquals("tok-1", r.getClaimToken());
        assertEquals("USD", r.getCurrency());
        assertEquals("https://github.com/u/r/file", r.getVerifyUrl());
    }

    @Test
    void no_args_constructor_leaves_fields_null() {
        ClaimRecord r = new ClaimRecord();
        assertNull(r.getClaimId());
        assertNull(r.getTimestamp());
        assertNull(r.getClaimToken());
        assertNull(r.getCurrency());
        assertNull(r.getVerifyUrl());
    }

    @Test
    void setters_update_each_field() {
        ClaimRecord r = new ClaimRecord();
        r.setClaimId("c");
        r.setTimestamp("t");
        r.setClaimToken("tk");
        r.setCurrency("EUR");
        r.setVerifyUrl("u");

        assertEquals("c", r.getClaimId());
        assertEquals("t", r.getTimestamp());
        assertEquals("tk", r.getClaimToken());
        assertEquals("EUR", r.getCurrency());
        assertEquals("u", r.getVerifyUrl());
    }
}
