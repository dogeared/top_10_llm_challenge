package dev.dogeared.model;

/**
 * Enum representing Redis key store prefixes used throughout the application.
 * Each prefix is automatically converted to lowercase for consistency.
 */
public enum KeyStorePrefix {
    EVENT,
    EGIFTER,
    CHALLENGE,
    ORDERED,
    ORDERED_META,
    COMPLETE,
    CLAIM,
    PICKUP,
    PICKUP_CLAIM;

    /**
     * Returns the lowercase string representation of this prefix.
     *
     * @return the lowercase string prefix
     */
    @Override
    public String toString() {
        return this.name().toLowerCase();
    }
}
