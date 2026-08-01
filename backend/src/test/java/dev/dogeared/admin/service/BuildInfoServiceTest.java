package dev.dogeared.admin.service;

import dev.dogeared.admin.service.BuildInfoService.BuildInfo;
import dev.dogeared.config.BuildInfoProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.mock.env.MockEnvironment;

import java.time.Instant;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * BuildInfoService reconciles three sources that are each absent in some environment: the Maven
 * build's build-info, git.properties, and Heroku's dyno-metadata vars. These cover which one wins
 * where, and that a missing or malformed source degrades to null instead of throwing.
 */
class BuildInfoServiceTest {

    private static final String FULL_SHA = "1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b";
    private static final String REPO = "https://github.com/dogeared/top_10_llm_challenge";

    private final MockEnvironment environment = new MockEnvironment();
    private final BuildInfoProperties props = new BuildInfoProperties();

    private static BuildProperties buildProperties(String version, Instant time) {
        Properties p = new Properties();
        if (version != null) {
            p.setProperty("version", version);
        }
        if (time != null) {
            p.setProperty("time", String.valueOf(time.toEpochMilli()));
        }
        return new BuildProperties(p);
    }

    private static GitProperties gitProperties(String commitId) {
        Properties p = new Properties();
        p.setProperty("commit.id", commitId);
        return new GitProperties(p);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private BuildInfo resolve(BuildProperties build, GitProperties git) {
        return new BuildInfoService(provider(build), provider(git), environment, props).buildInfo();
    }

    // --- version ---

    @Test
    void version_comesFromTheBuild_andLinksToItsGitHubTag() {
        BuildInfo info = resolve(buildProperties("4.8.0", Instant.now()), null);

        assertThat(info.version()).isEqualTo("4.8.0");
        assertThat(info.versionUrl()).isEqualTo(REPO + "/releases/tag/4.8.0");
    }

    @Test
    void version_isNullWithNoBuildInfoOnTheClasspath() {
        // What `mvn spring-boot:run` and a plain test context look like.
        BuildInfo info = resolve(null, null);

        assertThat(info.version()).isNull();
        assertThat(info.versionUrl()).isNull();
    }

    // --- commit ---

    @Test
    void commit_prefersTheHerokuSlugCommit_becauseItNamesTheRunningRelease() {
        environment.setProperty("HEROKU_SLUG_COMMIT", FULL_SHA);
        // A jar built from some other checkout would otherwise claim that checkout's commit.
        BuildInfo info = resolve(null, gitProperties("ffffffffffffffffffffffffffffffffffffffff"));

        assertThat(info.commitId()).isEqualTo(FULL_SHA);
        assertThat(info.shortCommitId()).isEqualTo("1a2b3c4");
        assertThat(info.commitUrl()).isEqualTo(REPO + "/commit/" + FULL_SHA);
    }

    @Test
    void commit_fallsBackToGitPropertiesOffHeroku() {
        BuildInfo info = resolve(null, gitProperties(FULL_SHA));

        assertThat(info.commitId()).isEqualTo(FULL_SHA);
        assertThat(info.shortCommitId()).isEqualTo("1a2b3c4");
    }

    @Test
    void commit_isNullWithNeitherSource() {
        BuildInfo info = resolve(buildProperties("4.8.0", Instant.now()), null);

        assertThat(info.commitId()).isNull();
        assertThat(info.shortCommitId()).isNull();
        assertThat(info.commitUrl()).isNull();
    }

    @Test
    void commit_shorterThanTheAbbreviationIsLeftAlone() {
        BuildInfo info = resolve(null, gitProperties("abc"));

        assertThat(info.shortCommitId()).isEqualTo("abc");
    }

    // --- released at ---

    @Test
    void releasedAt_isTheHerokuReleaseTimestampWhenPresent() {
        Instant released = Instant.parse("2026-07-31T18:22:04Z");
        environment.setProperty("HEROKU_RELEASE_CREATED_AT", released.toString());

        BuildInfo info = resolve(buildProperties("4.8.0", Instant.parse("2026-07-30T00:00:00Z")), null);

        assertThat(info.releasedAt()).isEqualTo(released);
        assertThat(info.releasedAtIsBuildTime()).isFalse();
    }

    @Test
    void releasedAt_fallsBackToBuildTime_andSaysSo() {
        Instant built = Instant.parse("2026-07-30T00:00:00Z");

        BuildInfo info = resolve(buildProperties("4.8.0", built), null);

        assertThat(info.releasedAt()).isEqualTo(built);
        // The pane relabels the row, so a local build time is never read as a production release.
        assertThat(info.releasedAtIsBuildTime()).isTrue();
    }

    @Test
    void releasedAt_ignoresAMalformedHerokuTimestamp() {
        Instant built = Instant.parse("2026-07-30T00:00:00Z");
        environment.setProperty("HEROKU_RELEASE_CREATED_AT", "not-a-timestamp");

        BuildInfo info = resolve(buildProperties("4.8.0", built), null);

        assertThat(info.releasedAt()).isEqualTo(built);
        assertThat(info.releasedAtIsBuildTime()).isTrue();
    }

    @Test
    void releasedAt_isNullWithNoTimestampAnywhere_andIsNotFlaggedAsBuildTime() {
        BuildInfo info = resolve(null, null);

        assertThat(info.releasedAt()).isNull();
        // Nothing to mislabel, so the row stays "Released: unknown".
        assertThat(info.releasedAtIsBuildTime()).isFalse();
    }

    // --- heroku release ---

    @Test
    void herokuRelease_comesFromDynoMetadata() {
        environment.setProperty("HEROKU_RELEASE_VERSION", "v142");

        assertThat(resolve(null, null).herokuRelease()).isEqualTo("v142");
    }

    @Test
    void herokuRelease_isNullWithoutDynoMetadata() {
        assertThat(resolve(null, null).herokuRelease()).isNull();
    }

    @Test
    void blankEnvVarsAreTreatedAsAbsent() {
        environment.setProperty("HEROKU_RELEASE_VERSION", "   ");
        environment.setProperty("HEROKU_SLUG_COMMIT", "");

        BuildInfo info = resolve(null, gitProperties(FULL_SHA));

        assertThat(info.herokuRelease()).isNull();
        assertThat(info.commitId()).isEqualTo(FULL_SHA);   // blank var must not mask git.properties
    }

    // --- repository url ---

    @Test
    void links_areOmittedWhenNoRepositoryIsConfigured() {
        props.setRepositoryUrl("  ");
        environment.setProperty("HEROKU_SLUG_COMMIT", FULL_SHA);

        BuildInfo info = resolve(buildProperties("4.8.0", Instant.now()), null);

        assertThat(info.version()).isEqualTo("4.8.0");     // value still shown
        assertThat(info.versionUrl()).isNull();            // just not linked
        assertThat(info.commitUrl()).isNull();
    }

    @Test
    void repositoryUrl_toleratesATrailingSlash() {
        props.setRepositoryUrl(REPO + "/");
        environment.setProperty("HEROKU_SLUG_COMMIT", FULL_SHA);

        BuildInfo info = resolve(buildProperties("4.8.0", Instant.now()), null);

        assertThat(info.versionUrl()).isEqualTo(REPO + "/releases/tag/4.8.0");
        assertThat(info.commitUrl()).isEqualTo(REPO + "/commit/" + FULL_SHA);
    }
}
