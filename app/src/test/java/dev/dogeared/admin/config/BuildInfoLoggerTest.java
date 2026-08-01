package dev.dogeared.admin.config;

import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.BuildInfoService.BuildInfo;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The startup line is what tells a deploy log which build went out, so it must survive the states
 * where the metadata is missing — a null-hostile format string here would turn a cosmetic gap into a
 * failed startup event.
 */
class BuildInfoLoggerTest {

    private static void logWith(BuildInfo info) {
        BuildInfoService service = mock(BuildInfoService.class);
        when(service.buildInfo()).thenReturn(info);

        new BuildInfoLogger(service).logBuildInfo();

        verify(service).buildInfo();
    }

    @Test
    void logsAFullyResolvedBuild() {
        logWith(new BuildInfo("4.8.0", "https://example.com/tag", "abcdef1234", "abcdef1",
            "https://example.com/commit", Instant.parse("2026-07-31T18:22:04Z"), false, "v142"));
    }

    @Test
    void logsWithoutThrowingWhenNothingIsResolved() {
        logWith(new BuildInfo(null, null, null, null, null, null, false, null));
    }

    @Test
    void logsWithoutThrowingOnABuildTimeFallback() {
        logWith(new BuildInfo("4.8.0", null, null, null, null,
            Instant.parse("2026-07-30T09:00:00Z"), true, null));
    }
}
