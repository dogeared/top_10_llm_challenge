package dev.dogeared.event;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Postgres-backed store for event definitions — the single seam both {@code EventService} (the app)
 * and {@code event-util} (the CLI) use. Maps the persistence {@link Event} to/from the app's
 * {@link EventDetails} DTO so callers never see the entity.
 *
 * <p>Uses the JPA transaction manager already present for admin RBAC (via {@link Transactional}) —
 * it deliberately does not create its own, which would break Spring Boot's JPA transaction manager
 * (see the note in {@code TranscriptPersistenceConfig}).
 */
@Service
public class EventStore {

    private final EventRepository repository;

    public EventStore(EventRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Optional<EventDetails> find(String name) {
        return repository.findById(name).map(EventStore::toDetails);
    }

    @Transactional(readOnly = true)
    public boolean exists(String name) {
        return name != null && repository.existsById(name);
    }

    /** All event names, sorted — backs the admin console grid and event-util's list. */
    @Transactional(readOnly = true)
    public List<String> names() {
        return repository.findAll().stream().map(Event::getName).sorted().toList();
    }

    /** Create or replace an event (and its currency rows) by name. */
    @Transactional
    public void save(String name, EventDetails details) {
        Event event = repository.findById(name).orElseGet(() -> new Event(name));
        apply(details, event);
        repository.save(event);
    }

    @Transactional
    public void delete(String name) {
        repository.deleteById(name);
    }

    /**
     * Atomically claim one prize. Returns true if a prize was claimed, false if the event was
     * already exhausted (or absent). See {@link EventRepository#incrementClaimed}.
     */
    @Transactional
    public boolean incrementClaimed(String name) {
        return repository.incrementClaimed(name) > 0;
    }

    // --- mapping ---

    private static void apply(EventDetails d, Event e) {
        e.setMaxPrizes(d.getMaxPrizes());
        // A new event has claimed nothing; keep the column non-null so the atomic increment and the
        // exhausted check stay simple. (EventDetails can't default this itself — see the 5-arg
        // constructor note in EventDetails / EventDetailsJacksonTest.)
        e.setClaimedPrizes(d.getClaimedPrizes() == null ? 0 : d.getClaimedPrizes());
        e.setStartDate(d.getStartDate());
        e.setEndDate(d.getEndDate());
        e.setTimezone(d.getTimezone());
        e.setCustomDomain(d.getCustomDomain());
        e.setTermsAndConditionsUrl(d.getTermsAndConditionsUrl());
        e.setSupportUrl(d.getSupportUrl());
        e.setLeaderboardQrCode(d.getLeaderboardQrCode());
        e.setLeaderboardRefresh(d.getLeaderboardRefresh());
        e.setPublicMachineMode(d.getPublicMachineMode());
        e.setMaxLevel(d.getMaxLevel());
        e.setCaptureTranscripts(d.getCaptureTranscripts());
        e.setTranscriptExposure(d.getTranscriptExposure());
        e.setChatbotTheme(d.getChatbotTheme());

        // Replace the currency rows wholesale (orphanRemoval handles the deletes).
        List<Event.CurrencyRow> rows = new ArrayList<>();
        if (d.getCurrencies() != null) {
            d.getCurrencies().forEach((code, c) -> rows.add(new Event.CurrencyRow(
                code, c.geteGifterProductId(), c.getPrizeValue(), c.getCulture(),
                joinRegions(c.getRegions()), c.getClaimStartDate(), c.getClaimEndDate())));
        }
        e.getCurrencies().clear();
        e.getCurrencies().addAll(rows);
    }

    private static EventDetails toDetails(Event e) {
        EventDetails d = new EventDetails();
        d.setMaxPrizes(e.getMaxPrizes());
        d.setClaimedPrizes(e.getClaimedPrizes());
        d.setStartDate(e.getStartDate());
        d.setEndDate(e.getEndDate());
        d.setTimezone(e.getTimezone());
        d.setCustomDomain(e.getCustomDomain());
        d.setTermsAndConditionsUrl(e.getTermsAndConditionsUrl());
        d.setSupportUrl(e.getSupportUrl());
        d.setLeaderboardQrCode(e.getLeaderboardQrCode());
        d.setLeaderboardRefresh(e.getLeaderboardRefresh());
        d.setPublicMachineMode(e.getPublicMachineMode());
        d.setMaxLevel(e.getMaxLevel());
        d.setCaptureTranscripts(e.getCaptureTranscripts());
        d.setTranscriptExposure(e.getTranscriptExposure());
        d.setChatbotTheme(e.getChatbotTheme());

        if (!e.getCurrencies().isEmpty()) {
            // LinkedHashMap by code for a stable order (matches the Redis map's iteration intent).
            Map<String, CurrencyDetails> currencies = new LinkedHashMap<>();
            e.getCurrencies().stream()
                .sorted((a, b) -> a.getCode().compareToIgnoreCase(b.getCode()))
                .forEach(row -> {
                    CurrencyDetails c = new CurrencyDetails();
                    c.seteGifterProductId(row.getEgifterProductId());
                    c.setPrizeValue(row.getPrizeValue());
                    c.setCulture(row.getCulture());
                    c.setRegions(splitRegions(row.getRegions()));
                    c.setClaimStartDate(row.getClaimStartDate());
                    c.setClaimEndDate(row.getClaimEndDate());
                    currencies.put(row.getCode(), c);
                });
            d.setCurrencies(currencies);
        }
        return d;
    }

    private static String joinRegions(List<String> regions) {
        return (regions == null || regions.isEmpty()) ? null : String.join(",", regions);
    }

    private static List<String> splitRegions(String csv) {
        if (csv == null || csv.isBlank()) {
            return null;
        }
        List<String> regions = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                regions.add(trimmed);
            }
        }
        return regions.isEmpty() ? null : regions;
    }
}
