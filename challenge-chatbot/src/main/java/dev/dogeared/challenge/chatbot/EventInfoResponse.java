package dev.dogeared.challenge.chatbot;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Public-facing event metadata shown in the chatbot page header. Dates are
 * pre-formatted in the event's own timezone (server-side) so the static HTML
 * doesn't have to know about timezone handling. Optional fields are omitted
 * from the JSON body when null so the UI can simply check for presence.
 *
 * `prizesAvailable` is the remaining headroom (maxPrizes - claimedPrizes),
 * deliberately framed as "prizes" rather than "gift cards" — the latter
 * would tip players off to the win condition before they've explored.
 *
 * `status` carries the event's current lifecycle state (ACTIVE / UPCOMING /
 * ENDED / EXHAUSTED / INVALID). The UI shows the chat interface only when
 * status is ACTIVE; otherwise it shows an event-status message in place of
 * the chat. Always present (never null), so the UI doesn't have to fall
 * through to "assume ACTIVE" if the field is missing.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventInfoResponse(
    String startDate,
    String endDate,
    Integer prizesAvailable,
    String termsAndConditionsUrl,
    String supportUrl,
    String status,
    // Number of levels in the chatbot Gauntlet, so the page header can show
    // "LEVEL 1 / N" on load before the first chat response arrives.
    Integer chatbotMaxLevel,
    // Whether this event runs on a shared public kiosk. The UI uses it to
    // DISABLE localStorage session-resume: on a shared machine, resuming a
    // prior player's session (and their prize) would leak it to the next
    // visitor. Personal-device (default-mode) events resume normally.
    Boolean publicMachineMode,
    // True only for a zero-prize (bragging-rights) event, so the UI drops every prize/claim
    // surface. Null otherwise (stripped from the body), which the UI reads as "prizes on".
    Boolean prizesDisabled
) {}
