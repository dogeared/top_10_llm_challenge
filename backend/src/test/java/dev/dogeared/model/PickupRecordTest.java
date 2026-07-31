package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickupRecordTest {

    @Test
    void accessors_returnConstructorValues() {
        PickupRecord record = new PickupRecord("compl-1", "tok-1", "USD");

        assertEquals("compl-1", record.completionId());
        assertEquals("tok-1", record.completionToken());
        assertEquals("USD", record.currency());
    }

    @Test
    void equalsAndHashCode_followRecordSemantics() {
        PickupRecord a = new PickupRecord("compl-1", "tok-1", "USD");
        PickupRecord b = new PickupRecord("compl-1", "tok-1", "USD");
        PickupRecord c = new PickupRecord("compl-2", "tok-1", "USD");

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }

    @Test
    void toString_containsFieldValues() {
        PickupRecord record = new PickupRecord("compl-1", "tok-1", "USD");
        assertTrue(record.toString().contains("compl-1"));
    }
}
