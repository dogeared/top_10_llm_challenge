package dev.dogeared.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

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
    
    public EventDetails() {}
    
    public EventDetails(
        Integer prizeValue, Integer maxPrizes, Integer claimedPrizes, Instant startDate, Instant endDate
    ) {
        this.prizeValue = prizeValue;
        this.maxPrizes = maxPrizes;
        this.claimedPrizes = claimedPrizes;
        this.startDate = startDate;
        this.endDate = endDate;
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
    
    public Instant getEndDate() {
        return endDate;
    }
    
    public void setEndDate(Instant endDate) {
        this.endDate = endDate;
    }
}