package dev.dogeared.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public class EventDetails {

    @JsonProperty("prizeValue")
    private Integer prizeValue;

    @JsonProperty("maxPrizes")
    private Integer maxPrizes;
    
    @JsonProperty("claimedPrizes")
    private Integer claimedPrizes;
    
    @JsonProperty("startDate")
    private Instant startDate;
    
    @JsonProperty("endDate")
    private Instant endDate;

    private Instant prizeClaimStartDate;

    private Instant prizeClaimEndDate;

    @JsonProperty("timezone")
    private String timezone;

    @JsonProperty("currencies")
    Map<String, CurrencyDetails> currencies;

    public EventDetails() {}
    
    public EventDetails(
        Integer prizeValue, Integer maxPrizes, Integer claimedPrizes,
        Instant startDate, Instant endDate, String timezone
    ) {
        this.prizeValue = prizeValue;
        this.maxPrizes = maxPrizes;
        this.claimedPrizes = claimedPrizes;
        this.startDate = startDate;
        this.endDate = endDate;
        this.timezone = timezone;
    }

    public Integer getPrizeValue() {
        return prizeValue;
    }

    public Integer setPrizeValue(Integer prizeValue) {
        return this.prizeValue = prizeValue;
    }

    public Integer getMaxPrizes() {
        return maxPrizes;
    }
    
    public void setMaxPrizes(Integer maxPrizes) {
        this.maxPrizes = maxPrizes;
    }
    
    public Integer getClaimedPrizes() {
        return claimedPrizes;
    }
    
    public void setClaimedPrizes(Integer claimedPrizes) {
        this.claimedPrizes = claimedPrizes;
    }
    
    public Instant getStartDate() {
        return startDate;
    }
    
    public void setStartDate(Instant startDate) {
        this.startDate = startDate;
    }

    public Instant getPrizeClaimStartDate () {
        return prizeClaimStartDate;
    }

    public Instant getEndDate() {
        return endDate;
    }

    public void setEndDate(Instant endDate) {
        this.endDate = endDate;
    }

    public void setPrizeClaimStartDate (Instant prizeClaimStartDate) {
        this.prizeClaimStartDate = prizeClaimStartDate;
    }

    public Instant getPrizeClaimEndDate () {
        return prizeClaimEndDate;
    }

    public void setPrizeClaimEndDate (Instant prizeClaimEndDate) {
        this.prizeClaimEndDate = prizeClaimEndDate;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public Map<String, CurrencyDetails> getCurrencies() {
        return currencies;
    }

    public void setCurrencies(Map<String, CurrencyDetails> currencies) {
        this.currencies = currencies;
    }

    public static class CurrencyDetails {
        private String eGifterProductId;

        private Integer prizeValue;

        private List<String> regions;

        public String geteGifterProductId() {
            return eGifterProductId;
        }

        public void seteGifterProductId(String eGifterProductId) {
            this.eGifterProductId = eGifterProductId;
        }

        public Integer getPrizeValue() {
            return prizeValue;
        }

        public void setPrizeValue(Integer prizeValue) {
            this.prizeValue = prizeValue;
        }

        public List<String> getRegions() {
            return regions;
        }

        public void setRegions(List<String> regions) {
            this.regions = regions;
        }
    }
}