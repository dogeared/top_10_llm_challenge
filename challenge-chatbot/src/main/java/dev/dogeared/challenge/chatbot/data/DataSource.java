package dev.dogeared.challenge.chatbot.data;

import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;

/**
 * A set of lookup tools the chatbot can call to answer in character from real data.
 * Implementations talk to fixed, public, keyless APIs only; arguments come from the model (so,
 * indirectly, the player) and are only ever used as URL-encoded query values, never as hosts or
 * paths.
 */
public interface DataSource {

    /** The tools the model sees. */
    List<ToolSpecification> specifications();

    /**
     * Runs one of this source's tools. Returns plain text for the model and never throws: a failed
     * lookup is an in-character "I couldn't check that", not a failed chat turn.
     *
     * @param toolName      one of the names in {@link #specifications()}
     * @param argumentsJson the tool call's JSON arguments
     */
    String execute(String toolName, String argumentsJson);
}
