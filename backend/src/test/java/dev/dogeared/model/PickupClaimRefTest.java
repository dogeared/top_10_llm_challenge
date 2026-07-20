package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickupClaimRefTest {

    @Test
    void accessors_returnConstructorValues() {
        PickupClaimRef ref = new PickupClaimRef("claim-1", "tok-1", "claim response text");

        assertEquals("claim-1", ref.claimId());
        assertEquals("tok-1", ref.claimToken());
        assertEquals("claim response text", ref.claimResponse());
    }

    @Test
    void claimResponse_maybeNull_beforeClaimSucceeds() {
        PickupClaimRef ref = new PickupClaimRef("claim-1", "tok-1", null);
        assertNull(ref.claimResponse());
    }

    @Test
    void equalsAndHashCode_followRecordSemantics() {
        PickupClaimRef a = new PickupClaimRef("claim-1", "tok-1", "resp");
        PickupClaimRef b = new PickupClaimRef("claim-1", "tok-1", "resp");
        PickupClaimRef c = new PickupClaimRef("claim-2", "tok-1", "resp");

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }

    @Test
    void toString_containsFieldValues() {
        PickupClaimRef ref = new PickupClaimRef("claim-1", "tok-1", "resp");
        assertTrue(ref.toString().contains("claim-1"));
    }
}
