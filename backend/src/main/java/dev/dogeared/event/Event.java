package dev.dogeared.event;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Persistence view of an event definition (the app keeps using {@code EventDetails} as its DTO;
 * {@link dev.dogeared.event.EventStore} maps between the two). Columns are annotated explicitly so
 * the Hibernate-generated schema (H2, used by the full-context tests) matches Flyway's
 * {@code V4__create_events.sql} field-for-field.
 *
 * <p>Currencies are an {@link ElementCollection} — a child table owned entirely by the event, with
 * no independent identity — so saving an event replaces its currency rows in one shot.
 */
@Entity
@Table(name = "events")
public class Event {

    @Id
    @Column(name = "name")
    private String name;

    @Column(name = "max_prizes")
    private Integer maxPrizes;

    @Column(name = "claimed_prizes")
    private Integer claimedPrizes;

    @Column(name = "start_date")
    private Instant startDate;

    @Column(name = "end_date")
    private Instant endDate;

    @Column(name = "timezone")
    private String timezone;

    @Column(name = "custom_domain")
    private String customDomain;

    @Column(name = "terms_and_conditions_url")
    private String termsAndConditionsUrl;

    @Column(name = "support_url")
    private String supportUrl;

    @Column(name = "leaderboard_qr_code")
    private Boolean leaderboardQrCode;

    @Column(name = "leaderboard_refresh")
    private Integer leaderboardRefresh;

    @Column(name = "public_machine_mode")
    private Boolean publicMachineMode;

    @Column(name = "max_level")
    private Integer maxLevel;

    @Column(name = "capture_transcripts")
    private Boolean captureTranscripts;

    @Column(name = "transcript_exposure")
    private String transcriptExposure;

    @Column(name = "chatbot_theme", length = 500)
    private String chatbotTheme;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_currencies", joinColumns = @JoinColumn(name = "event_name"))
    private List<CurrencyRow> currencies = new ArrayList<>();

    protected Event() {
    }

    public Event(String name) {
        this.name = name;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    /** One currency's payout config. Mirrors {@code EventDetails.CurrencyDetails}. */
    @Embeddable
    public static class CurrencyRow {

        @Column(name = "code")
        private String code;

        @Column(name = "egifter_product_id")
        private String egifterProductId;

        @Column(name = "prize_value")
        private Integer prizeValue;

        @Column(name = "culture")
        private String culture;

        // Comma-joined, matching how the admin UI already round-trips regions.
        @Column(name = "regions")
        private String regions;

        // When prizes in this currency can be claimed (see EventDetails.CurrencyDetails).
        @Column(name = "claim_start_date")
        private Instant claimStartDate;

        @Column(name = "claim_end_date")
        private Instant claimEndDate;

        protected CurrencyRow() {
        }

        public CurrencyRow(String code, String egifterProductId, Integer prizeValue,
                           String culture, String regions,
                           Instant claimStartDate, Instant claimEndDate) {
            this.code = code;
            this.egifterProductId = egifterProductId;
            this.prizeValue = prizeValue;
            this.culture = culture;
            this.regions = regions;
            this.claimStartDate = claimStartDate;
            this.claimEndDate = claimEndDate;
        }

        public String getCode() {
            return code;
        }

        public String getEgifterProductId() {
            return egifterProductId;
        }

        public Integer getPrizeValue() {
            return prizeValue;
        }

        public String getCulture() {
            return culture;
        }

        public String getRegions() {
            return regions;
        }

        public Instant getClaimStartDate() {
            return claimStartDate;
        }

        public Instant getClaimEndDate() {
            return claimEndDate;
        }
    }

    // --- getters / setters ---

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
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

    public List<CurrencyRow> getCurrencies() {
        return currencies;
    }

    public void setCurrencies(List<CurrencyRow> currencies) {
        this.currencies = currencies;
    }
}
