package dev.dogeared.model;

import java.util.List;

/**
 * One level's slice of a {@link TranscriptView}. When {@code unlocked} is false
 * (the viewer hasn't cleared this level yet) {@code messages} is empty and only
 * {@code messageCount} is exposed as a teaser stat.
 */
public record TranscriptLevelSegment(
    int level,
    boolean unlocked,
    int messageCount,
    List<TranscriptViewMessage> messages
) {}
