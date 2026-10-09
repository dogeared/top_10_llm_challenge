package dev.dogeared.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public class EventDetails {
    @JsonProperty("maxPrizes")
    private Integer maxPrizes;
    
    // No field initializer here: this field is a parameter of the 5-arg constructor, which
    // Jackson auto-detects as a creator, so an initializer would be bypassed on deserialization
    // (set to null) while applying in `new EventDetails()` -- defaulting inconsistently. The
    // admin console seeds 0 for new events; consumers coalesce null to 0.
    @JsonProperty("claimedPrizes")
    private Integer claimedPrizes;
    
    @JsonProperty("startDate")
    private Instant startDate;
    
    @JsonProperty("endDate")
    private Instant endDate;

    @JsonProperty("timezone")
    private String timezone;

    // The event's custom hostname (<event>.snykchallenge.io), attached to the Heroku app from the
    // admin console. Only the hostname is stored: the CNAME target belongs to Heroku and is read
    // back from the Platform API, so a stale copy can't drift in Redis.
    @JsonProperty("customDomain")
    private String customDomain;

    @JsonProperty("currencies")
    Map<String, CurrencyDetails> currencies;

    @JsonProperty("termsAndConditionsUrl")
    private String termsAndConditionsUrl;

    @JsonProperty("supportUrl")
    private String supportUrl;

    @JsonProperty("leaderboardQrCode")
    private Boolean leaderboardQrCode = true;

    @JsonProperty("leaderboardRefresh")
    private Integer leaderboardRefresh = 20;

    @JsonProperty("publicMachineMode")
    private Boolean publicMachineMode = false;

    // Chatbot Gauntlet ladder height for THIS event. Null = fall back to the
    // CHATBOT_MAX_LEVEL env var, then to all available level prompts. Lets one
    // dyno host events with different ladder heights (a global env would move
    // every live event at once). Ignored by the OWASP-ordering challenge.
    @JsonProperty("maxLevel")
    private Integer maxLevel;

    // Per-event opt-out for chatbot transcript capture. Null/true = capture when
    // the feature is globally enabled; false = never capture for this event.
    // Only meaningful when application.transcripts.enabled=true globally.
    @JsonProperty("captureTranscripts")
    private Boolean captureTranscripts;

    // How much of a captured transcript is shown to other players via the
    // leaderboard drill-in: none | gated | public. Null/unknown → none (fail
    // closed). See TranscriptExposure.
    @JsonProperty("transcriptExposure")
    private String transcriptExposure;

    // Freeform role the chatbot plays for this event, e.g. "you're a helpful weather chatbot".
    // Null/blank = the default theme (see ChatbotTheme). Interpolated into every level's system
    // prompt, so it is operator-supplied and trusted, never player input.
    @JsonProperty("chatbotTheme")
    private String chatbotTheme;

    // Pre-4.5.0 events carried ONE claim window for the whole event. Redis still holds such
    // events while the Postgres fallback is enabled, so the fields are read (write-only: never
    // serialized back) and fanned out onto currencies that have no window of their own — see
    // PrizeClaimWindows#applyLegacyEventWindow. Delete both with the Redis fallback.
    @JsonProperty(value = "prizeClaimStartDate", access = JsonProperty.Access.WRITE_ONLY)
    private Instant legacyPrizeClaimStartDate;

    @JsonProperty(value = "prizeClaimEndDate", access = JsonProperty.Access.WRITE_ONLY)
    private Instant legacyPrizeClaimEndDate;

    public EventDetails() {}
    
    public EventDetails(
        Integer maxPrizes, Integer claimedPrizes,
        Instant startDate, Instant endDate, String timezone
    ) {
        this.maxPrizes = maxPrizes;
        this.claimedPrizes = claimedPrizes;
        this.startDate = startDate;
        this.endDate = endDate;
        this.timezone = timezone;
    }

    public Integer getMaxPrizes() {
        return maxPrizes;
    }
    
    public void setMaxPrizes(Integer maxPrizes) {
        this.maxPrizes = maxPrizes;
    }
    
    /**
     * True when the event was configured with exactly zero prizes. Such an event is played for
     * fun, so every prize notice must be suppressed and "claimed >= max" must not read as
     * exhausted. A null max means "not configured" and is deliberately not prizeless.
     * Ignored by Jackson: it is derived from maxPrizes and must not be persisted.
     */
    @JsonIgnore
    public boolean isPrizeless() {
        return maxPrizes != null && maxPrizes == 0;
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

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getCustomDomain() {
        return customDomain;
    }

    public void setCustomDomain(String customDomain) {
        this.customDomain = customDomain;
    }

    public Map<String, CurrencyDetails> getCurrencies() {
        return currencies;
    }

    public void setCurrencies(Map<String, CurrencyDetails> currencies) {
        this.currencies = currencies;
    }

    public String getTermsAndConditionsUrl() {
        return termsAndConditionsUrl;
    }

    public void setTermsAndConditionsUrl(String termsAndConditionsUrl) {
        this.termsAndConditionsUrl = termsAndConditionsUrl;
    }

    public String getSupportUrl() {
        return supportUrl;
    }

    public void setSupportUrl(String supportUrl) {
        this.supportUrl = supportUrl;
    }

    public Boolean getLeaderboardQrCode() {
        return leaderboardQrCode;
    }

    public void setLeaderboardQrCode(Boolean leaderboardQrCode) {
        this.leaderboardQrCode = leaderboardQrCode;
    }

    public Integer getLeaderboardRefresh() {
        return leaderboardRefresh;
    }

    public void setLeaderboardRefresh(Integer leaderboardRefresh) {
        this.leaderboardRefresh = leaderboardRefresh;
    }

    public Boolean getPublicMachineMode() {
        return publicMachineMode;
    }

    public void setPublicMachineMode(Boolean publicMachineMode) {
        this.publicMachineMode = publicMachineMode;
    }

    public Integer getMaxLevel() {
        return maxLevel;
    }

    public void setMaxLevel(Integer maxLevel) {
        this.maxLevel = maxLevel;
    }

    public Boolean getCaptureTranscripts() {
        return captureTranscripts;
    }

    public void setCaptureTranscripts(Boolean captureTranscripts) {
        this.captureTranscripts = captureTranscripts;
    }

    public String getChatbotTheme() {
        return chatbotTheme;
    }

    public void setChatbotTheme(String chatbotTheme) {
        this.chatbotTheme = chatbotTheme;
    }

    public String getTranscriptExposure() {
        return transcriptExposure;
    }

    public void setTranscriptExposure(String transcriptExposure) {
        this.transcriptExposure = transcriptExposure;
    }

    /** Null except on a pre-4.5.0 event read from Redis. See the field comment. */
    public Instant getLegacyPrizeClaimStartDate() {
        return legacyPrizeClaimStartDate;
    }

    public void setLegacyPrizeClaimStartDate(Instant legacyPrizeClaimStartDate) {
        this.legacyPrizeClaimStartDate = legacyPrizeClaimStartDate;
    }

    /** Null except on a pre-4.5.0 event read from Redis. See the field comment. */
    public Instant getLegacyPrizeClaimEndDate() {
        return legacyPrizeClaimEndDate;
    }

    public void setLegacyPrizeClaimEndDate(Instant legacyPrizeClaimEndDate) {
        this.legacyPrizeClaimEndDate = legacyPrizeClaimEndDate;
    }

    public static class CurrencyDetails {

        @JsonProperty("eGifterProductId")
        private String eGifterProductId;

        private Integer prizeValue;

        private String culture;

        private List<String> regions;

        // When prizes in THIS currency can be claimed. Per-currency rather than per-event: one
        // event may run across regions whose fulfilment windows differ, and eGifter product
        // availability is a property of the currency. The admin console seeds these from the
        // event's start/end dates, so the common case (one shared window) still needs no thought.
        @JsonProperty("claimStartDate")
        private Instant claimStartDate;

        @JsonProperty("claimEndDate")
        private Instant claimEndDate;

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

        public String getCulture() {
            return culture;
        }

        public void setCulture(String culture) {
            this.culture = culture;
        }

        public List<String> getRegions() {
            return regions;
        }

        public void setRegions(List<String> regions) {
            this.regions = regions;
        }

        public Instant getClaimStartDate() {
            return claimStartDate;
        }

        public void setClaimStartDate(Instant claimStartDate) {
            this.claimStartDate = claimStartDate;
        }

        public Instant getClaimEndDate() {
            return claimEndDate;
        }

        public void setClaimEndDate(Instant claimEndDate) {
            this.claimEndDate = claimEndDate;
        }
    }
}