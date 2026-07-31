package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickupResponseTest {

    @Test
    void accessors_returnConstructorValues() {
        PickupResponse response = new PickupResponse(
            "compl-1", "tok-1", "USD", "claim-1", "claim-tok-1", "claim response text", true
        );

        assertEquals("compl-1", response.completionId());
        assertEquals("tok-1", response.completionToken());
        assertEquals("USD", response.currency());
        assertEquals("claim-1", response.claimId());
        assertEquals("claim-tok-1", response.claimToken());
        assertEquals("claim response text", response.claimResponse());
        assertTrue(response.autoClaim());
    }

    @Test
    void optionalClaimFields_maybeNull_beforeProofSubmitted() {
        PickupResponse response = new PickupResponse("compl-1", "tok-1", "USD", null, null, null, false);

        assertNull(response.claimId());
        assertNull(response.claimToken());
        assertNull(response.claimResponse());
        assertFalse(response.autoClaim());   // nothing to claim until proof is in
    }

    @Test
    void equalsAndHashCode_followRecordSemantics() {
        PickupResponse a = new PickupResponse("compl-1", "tok-1", "USD", null, null, null, false);
        PickupResponse b = new PickupResponse("compl-1", "tok-1", "USD", null, null, null, false);
        PickupResponse c = new PickupResponse("compl-2", "tok-1", "USD", null, null, null, false);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }

    @Test
    void toString_containsFieldValues() {
        PickupResponse response = new PickupResponse("compl-1", "tok-1", "USD", null, null, null, false);
        assertTrue(response.toString().contains("compl-1"));
    }
}
