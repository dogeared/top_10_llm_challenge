package dev.dogeared.service;

import dev.dogeared.model.alias.ColorDictionary;
import dev.dogeared.model.alias.AdjectiveDictionary;
import dev.dogeared.model.alias.CyberDictionary;

import java.util.UUID;

public class AliasUtils {

    public static String generateAlias(String uuid) {
        if (uuid == null) {
            throw new IllegalArgumentException("UUID cannot be null");
        }

        UUID parsedUuid = UUID.fromString(uuid);

        long mostSignificantBits = parsedUuid.getMostSignificantBits();
        long leastSignificantBits = parsedUuid.getLeastSignificantBits();

        long combinedHash = mostSignificantBits ^ leastSignificantBits;

        int colorIndex = Math.abs((int) (combinedHash % ColorDictionary.words.length));
        int adjectiveIndex = Math.abs((int) ((combinedHash >> 16) % AdjectiveDictionary.words.length));
        int cyberIndex = Math.abs((int) ((combinedHash >> 32) % CyberDictionary.words.length));

        return ColorDictionary.words[colorIndex] + "-" +
               AdjectiveDictionary.words[adjectiveIndex] + "-" +
               CyberDictionary.words[cyberIndex];
    }
}