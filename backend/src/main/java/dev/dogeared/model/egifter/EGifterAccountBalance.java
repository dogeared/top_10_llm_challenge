package dev.dogeared.model.egifter;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * eGifter's {@code GET /v1/AccountBalance} response. Funds are held per currency, so one call
 * answers for exactly one currency code. Fields are pinned with {@code @JsonProperty} for the
 * same reason as the other eGifter models (see the Jackson 3 note in TODO.md).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class EGifterAccountBalance {
    @JsonProperty("available")
    private Double available;

    @JsonProperty("pending")
    private Double pending;

    @JsonProperty("currencyCode")
    private String currencyCode;

    public Double getAvailable() {
        return available;
    }

    public void setAvailable(Double available) {
        this.available = available;
    }

    public Double getPending() {
        return pending;
    }

    public void setPending(Double pending) {
        this.pending = pending;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(String currencyCode) {
        this.currencyCode = currencyCode;
    }
}
