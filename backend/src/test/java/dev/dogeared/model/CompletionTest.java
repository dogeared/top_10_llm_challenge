package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompletionTest {

    @Test
    void no_args_constructor_seeds_timestamp_now() {
        Completion c = new Completion();
        assertNotNull(c.getTimestamp(), "timestamp seeded by no-arg constructor");
        assertNull(c.getVerifyUrl());
        assertNull(c.getCompletionId());
        assertNull(c.getPrizeInfo());
    }

    @Test
    void all_args_constructor_populates_fields_and_seeds_timestamp() {
        Completion.PrizeInfo prize = new Completion.PrizeInfo(
            "ord-1", "PO-1", "claim-1", "https://e.gift/link", "answer"
        );
        Completion c = new Completion("https://github.com/u/r", "comp-1", prize);

        assertNotNull(c.getTimestamp());
        assertEquals("https://github.com/u/r", c.getVerifyUrl());
        assertEquals("comp-1", c.getCompletionId());
        assertEquals(prize, c.getPrizeInfo());
    }

    @Test
    void setters_round_trip_every_field() {
        Completion c = new Completion();
        c.setTimestamp("2026-05-07T12:00:00Z");
        c.setVerifyUrl("u");
        c.setCompletionId("id");
        Completion.PrizeInfo prize = new Completion.PrizeInfo();
        c.setPrizeInfo(prize);

        assertEquals("2026-05-07T12:00:00Z", c.getTimestamp());
        assertEquals("u", c.getVerifyUrl());
        assertEquals("id", c.getCompletionId());
        assertEquals(prize, c.getPrizeInfo());
    }

    @Test
    void prize_info_no_args_constructor_leaves_fields_null() {
        Completion.PrizeInfo p = new Completion.PrizeInfo();
        assertNull(p.getOrderId());
        assertNull(p.getPoNumber());
        assertNull(p.getClaimId());
        assertNull(p.getClaimLink());
        assertNull(p.getClaimLinkChallengeAnswer());
    }

    @Test
    void prize_info_all_args_constructor_populates_every_field() {
        Completion.PrizeInfo p = new Completion.PrizeInfo(
            "ord-1", "PO-2", "claim-3", "https://e.gift/link", "the-answer"
        );
        assertEquals("ord-1", p.getOrderId());
        assertEquals("PO-2", p.getPoNumber());
        assertEquals("claim-3", p.getClaimId());
        assertEquals("https://e.gift/link", p.getClaimLink());
        assertEquals("the-answer", p.getClaimLinkChallengeAnswer());
    }

    @Test
    void prize_info_setters_round_trip_every_field() {
        Completion.PrizeInfo p = new Completion.PrizeInfo();
        p.setOrderId("o");
        p.setPoNumber("po");
        p.setClaimId("c");
        p.setClaimLink("l");
        p.setClaimLinkChallengeAnswer("a");

        assertEquals("o", p.getOrderId());
        assertEquals("po", p.getPoNumber());
        assertEquals("c", p.getClaimId());
        assertEquals("l", p.getClaimLink());
        assertEquals("a", p.getClaimLinkChallengeAnswer());
    }
}
