package dev.dogeared.admin.service;

import dev.dogeared.config.BuildInfoProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * What is actually running: version, commit, and when it was released — for the admin console's
 * Build info pane.
 *
 * <p>Assembled from three sources, because no single one is available everywhere:
 *
 * <ul>
 *   <li>{@link BuildProperties} / {@link GitProperties} — generated at build time (see the
 *       spring-boot and git-commit-id plugin executions in {@code app/pom.xml}). Both are optional
 *       beans: they only exist when their resource was generated, so a plain {@code mvn spring-boot:run}
 *       or a test context has neither.
 *   <li>Heroku dyno metadata ({@code HEROKU_RELEASE_VERSION}, {@code HEROKU_RELEASE_CREATED_AT},
 *       {@code HEROKU_SLUG_COMMIT}) — the only source that knows which release is live. Present only
 *       when {@code heroku labs:enable runtime-dyno-metadata} has been run for the app.
 * </ul>
 *
 * <p>Heroku wins on the commit, because it reports what the running slug was built from; Heroku also
 * builds the slug with no {@code .git} present, so {@code GitProperties} is normally absent there and
 * present locally. Every field degrades to null rather than throwing — a console that won't render
 * because it can't name its own commit would be worse than one that says "unknown".
 */
@Service
public class BuildInfoService {

    /** Long enough to be unambiguous in this repo, short enough to read. */
    private static final int SHORT_SHA_LENGTH = 7;

    /**
     * One resolved view of the running build. Any field may be null, meaning "this environment
     * can't tell us" — the pane renders those as "unknown" rather than hiding the row, so a missing
     * value is visible instead of silently absent.
     *
     * @param version         e.g. {@code 4.8.0}, from the Maven build
     * @param versionUrl      the GitHub tag for that version, or null with no repository configured
     * @param commitId        full commit sha, for the link
     * @param shortCommitId   first {@value #SHORT_SHA_LENGTH} chars, for display
     * @param commitUrl       the GitHub commit page, or null
     * @param releasedAt      when the running release was cut (Heroku) or the jar was built
     * @param releasedAtIsBuildTime  true when {@code releasedAt} is the build time because Heroku's
     *                               release timestamp wasn't available — the pane labels it, so a
     *                               local build time is never mistaken for a production release
     * @param herokuRelease   e.g. {@code v142}, or null off-Heroku / without dyno metadata
     */
    public record BuildInfo(
        String version,
        String versionUrl,
        String commitId,
        String shortCommitId,
        String commitUrl,
        Instant releasedAt,
        boolean releasedAtIsBuildTime,
        String herokuRelease
    ) {}

    private final ObjectProvider<BuildProperties> buildProperties;
    private final ObjectProvider<GitProperties> gitProperties;
    private final Environment environment;
    private final BuildInfoProperties props;

    public BuildInfoService(ObjectProvider<BuildProperties> buildProperties,
                            ObjectProvider<GitProperties> gitProperties,
                            Environment environment,
                            BuildInfoProperties props) {
        this.buildProperties = buildProperties;
        this.gitProperties = gitProperties;
        this.environment = environment;
        this.props = props;
    }

    /** Resolved fresh on each call: the Heroku vars are fixed per dyno, but the beans are cheap. */
    public BuildInfo buildInfo() {
        BuildProperties build = buildProperties.getIfAvailable();
        GitProperties git = gitProperties.getIfAvailable();

        String version = build == null ? null : blankToNull(build.getVersion());
        String commitId = resolveCommitId(git);
        Instant herokuReleasedAt = parseInstant(env("HEROKU_RELEASE_CREATED_AT"));
        Instant buildTime = build == null ? null : build.getTime();

        boolean fellBackToBuildTime = herokuReleasedAt == null;
        Instant releasedAt = fellBackToBuildTime ? buildTime : herokuReleasedAt;

        return new BuildInfo(
            version,
            tagUrl(version),
            commitId,
            shorten(commitId),
            commitUrl(commitId),
            releasedAt,
            fellBackToBuildTime && releasedAt != null,
            env("HEROKU_RELEASE_VERSION")
        );
    }

    /**
     * Heroku's slug commit first: it names what the running release was built from, whereas
     * git.properties names whatever checkout produced the jar — the same thing in CI, but not when
     * someone builds locally and pushes.
     */
    private String resolveCommitId(GitProperties git) {
        String fromHeroku = env("HEROKU_SLUG_COMMIT");
        if (fromHeroku != null) {
            return fromHeroku;
        }
        return git == null ? null : blankToNull(git.getCommitId());
    }

    private String tagUrl(String version) {
        String repo = props.getRepositoryUrl();
        return (repo == null || version == null) ? null : repo + "/releases/tag/" + version;
    }

    private String commitUrl(String commitId) {
        String repo = props.getRepositoryUrl();
        return (repo == null || commitId == null) ? null : repo + "/commit/" + commitId;
    }

    private static String shorten(String commitId) {
        if (commitId == null) {
            return null;
        }
        return commitId.length() <= SHORT_SHA_LENGTH ? commitId : commitId.substring(0, SHORT_SHA_LENGTH);
    }

    /** Env vars are read through Environment so tests don't have to mutate the process env. */
    private String env(String name) {
        return blankToNull(environment.getProperty(name));
    }

    /** A malformed timestamp is treated as absent — never a reason to fail the console. */
    private static Instant parseInstant(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
