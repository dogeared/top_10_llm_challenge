package dev.dogeared.challenge.chatbot;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The "How did I do that?" teaching payload surfaced when a player clears a
 * level. Maps the level's defense to the OWASP LLM Top 10 category it
 * demonstrates so the win doubles as a lesson (the whole point of the booth
 * game). Held server-side per level, not derived from user input.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EduReveal(
    String owaspId,
    String title,
    String explanation,
    String url
) {}
