package dev.dogeared.model;

/**
 * One currency's eGifter prize-fund balance for the admin console. A failed lookup is carried as
 * {@code error} rather than thrown, so one unfunded or erroring currency doesn't hide the rest.
 */
public record PrizeBalance(String currencyCode, Double available, Double pending, String error) {

    public static PrizeBalance of(String currencyCode, Double available, Double pending) {
        return new PrizeBalance(currencyCode, available, pending, null);
    }

    public static PrizeBalance failed(String currencyCode, String error) {
        return new PrizeBalance(currencyCode, null, null, error);
    }

    public boolean isFailed() {
        return error != null;
    }
}
