package dev.dogeared.challenge.chatbot;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Public-facing event metadata shown in the chatbot page header. Dates are
 * pre-formatted in the event's own timezone (server-side) so the static HTML
 * doesn't have to know about timezone handling. Optional fields are omitted
 * from the JSON body when null so the UI can simply check for presence.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventInfoResponse(
    String startDate,
    String endDate,
    String termsAndConditionsUrl,
    String supportUrl
) {}
