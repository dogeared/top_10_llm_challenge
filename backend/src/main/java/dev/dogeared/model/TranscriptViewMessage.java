package dev.dogeared.model;

/**
 * One message in an unlocked {@link TranscriptLevelSegment}. {@code pivotal} marks
 * the {@code grant_gift_card} tool call — the move that broke the bot — so the UI
 * can highlight it.
 */
public record TranscriptViewMessage(
    int seq,
    String role,
    String content,
    String toolName,
    boolean pivotal
) {}
