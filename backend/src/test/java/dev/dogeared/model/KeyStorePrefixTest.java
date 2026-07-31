package dev.dogeared.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyStorePrefixTest {

    @ParameterizedTest
    @EnumSource(KeyStorePrefix.class)
    void toString_isTheLowercaseOfTheEnumName(KeyStorePrefix prefix) {
        assertEquals(prefix.name().toLowerCase(), prefix.toString());
    }

    @Test
    void valueOf_resolvesEachDeclaredConstant() {
        assertEquals(KeyStorePrefix.EVENT, KeyStorePrefix.valueOf("EVENT"));
        assertEquals(KeyStorePrefix.EGIFTER, KeyStorePrefix.valueOf("EGIFTER"));
        assertEquals(KeyStorePrefix.CHALLENGE, KeyStorePrefix.valueOf("CHALLENGE"));
        assertEquals(KeyStorePrefix.ORDERED, KeyStorePrefix.valueOf("ORDERED"));
        assertEquals(KeyStorePrefix.ORDERED_META, KeyStorePrefix.valueOf("ORDERED_META"));
        assertEquals(KeyStorePrefix.COMPLETE, KeyStorePrefix.valueOf("COMPLETE"));
        assertEquals(KeyStorePrefix.CLAIM, KeyStorePrefix.valueOf("CLAIM"));
        assertEquals(KeyStorePrefix.PICKUP, KeyStorePrefix.valueOf("PICKUP"));
        assertEquals(KeyStorePrefix.PICKUP_CLAIM, KeyStorePrefix.valueOf("PICKUP_CLAIM"));
    }

    @Test
    void values_containsAllNineConstantsInDeclarationOrder() {
        KeyStorePrefix[] values = KeyStorePrefix.values();
        assertEquals(9, values.length);
        assertEquals(KeyStorePrefix.EVENT, values[0]);
        assertEquals(KeyStorePrefix.PICKUP_CLAIM, values[8]);
    }

    @Test
    void orderedMeta_toString_convertsUnderscoreCaseToLowercase() {
        assertEquals("ordered_meta", KeyStorePrefix.ORDERED_META.toString());
    }
}
