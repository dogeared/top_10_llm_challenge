package dev.dogeared.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AliasUtilsTest {

    @Test
    void testGenerateAlias_withValidUuid_returnsCorrectFormat() {
        String uuid = "550e8400-e29b-41d4-a716-446655440000";
        String alias = AliasUtils.generateAlias(uuid);

        String[] parts = alias.split("-");
        assertEquals(3, parts.length, "Alias should have exactly 3 parts separated by dashes");
        assertFalse(parts[0].isEmpty(), "Color part should not be empty");
        assertFalse(parts[1].isEmpty(), "Adjective part should not be empty");
        assertFalse(parts[2].isEmpty(), "Cyber part should not be empty");
    }

    @Test
    void testGenerateAlias_sameUuidProducesSameResult() {
        String uuid = "550e8400-e29b-41d4-a716-446655440000";
        String alias1 = AliasUtils.generateAlias(uuid);
        String alias2 = AliasUtils.generateAlias(uuid);

        assertEquals(alias1, alias2, "Same UUID should always produce the same alias");
    }

    @Test
    void testGenerateAlias_differentUuidsProduceDifferentResults() {
        String uuid1 = "550e8400-e29b-41d4-a716-446655440000";
        String uuid2 = "6ba7b810-9dad-11d1-80b4-00c04fd430c8";

        String alias1 = AliasUtils.generateAlias(uuid1);
        String alias2 = AliasUtils.generateAlias(uuid2);

        assertNotEquals(alias1, alias2, "Different UUIDs should produce different aliases");
    }

    @Test
    void testGenerateAlias_withNullUuid_throwsException() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> AliasUtils.generateAlias(null)
        );
        assertEquals("UUID cannot be null", exception.getMessage());
    }

    @Test
    void testGenerateAlias_withInvalidUuid_throwsException() {
        String invalidUuid = "not-a-valid-uuid";
        assertThrows(IllegalArgumentException.class, () -> AliasUtils.generateAlias(invalidUuid));
    }

    @Test
    void testGenerateAlias_multipleCallsWithRandomUuids() {
        for (int i = 0; i < 100; i++) {
            String uuid = UUID.randomUUID().toString();
            String alias1 = AliasUtils.generateAlias(uuid);
            String alias2 = AliasUtils.generateAlias(uuid);

            assertEquals(alias1, alias2, "Multiple calls with same UUID should produce same result");
        }
    }

    @Test
    void testAliasDictionaryStats() {
        System.out.println("ColorDictionary size: " + dev.dogeared.model.alias.ColorDictionary.words.length);
        System.out.println("AdjectiveDictionary size: " + dev.dogeared.model.alias.AdjectiveDictionary.words.length);
        System.out.println("CyberDictionary size: " + dev.dogeared.model.alias.CyberDictionary.words.length);
    }
}