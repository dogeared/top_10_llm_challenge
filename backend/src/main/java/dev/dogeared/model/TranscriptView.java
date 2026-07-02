package dev.dogeared.model;

import java.util.List;

/**
 * A player-facing, spoiler-gated view of a transcript. Built by
 * {@code TranscriptViewService} from a stored {@link ChatTranscript}; carries only
 * redacted, already-persisted content (never system prompts or the L4 auth code).
 *
 * @param alias    the public leaderboard alias of the transcript's owner (null for an own-replay view)
 * @param maxLevelReached the highest level the owner attempted
 * @param maxLevelCleared the highest level the owner cleared
 * @param outcome  IN_PROGRESS | CLEARED_L{n} | FINAL_WIN
 * @param exposure effective exposure applied (GATED or PUBLIC)
 * @param own      true when this is the requester's own transcript (all levels unlocked)
 * @param segments one entry per attempted level, in order
 */
public record TranscriptView(
    String alias,
    int maxLevelReached,
    int maxLevelCleared,
    String outcome,
    String exposure,
    boolean own,
    List<TranscriptLevelSegment> segments
) {}
