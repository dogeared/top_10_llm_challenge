package dev.dogeared.admin.ui;

import dev.dogeared.admin.service.BuildInfoService.BuildInfo;

import java.time.Instant;

/** Shared BuildInfo values, so every admin-UI test renders the pane from the same known build. */
final class BuildInfoFixtures {

    static final String VERSION = "4.8.0";
    static final String COMMIT = "1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b";
    static final String SHORT_COMMIT = "1a2b3c4";
    static final String REPO = "https://github.com/dogeared/top_10_llm_challenge";
    static final Instant RELEASED_AT = Instant.parse("2026-07-31T18:22:04Z");
    static final String HEROKU_RELEASE = "v142";

    private BuildInfoFixtures() {
    }

    /** Everything resolved — a real Heroku dyno with dyno metadata enabled. */
    static BuildInfo everything() {
        return new BuildInfo(
            VERSION, REPO + "/releases/tag/" + VERSION,
            COMMIT, SHORT_COMMIT, REPO + "/commit/" + COMMIT,
            RELEASED_AT, false, HEROKU_RELEASE);
    }

    /** Nothing resolved — a context with no build-info, no git.properties, and no Heroku vars. */
    static BuildInfo nothing() {
        return new BuildInfo(null, null, null, null, null, null, false, null);
    }
}
