package dev.dogeared.admin.config;

import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.BuildInfoService.BuildInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Logs the running build once at startup — the same facts the admin console's Build info pane shows,
 * for when the answer is wanted from {@code heroku logs} rather than a browser.
 *
 * <p>It also makes a broken metadata pipeline obvious: if the build-info or git plugin stops feeding
 * Spring, this line says "unknown" in the deploy log instead of the console quietly under-reporting.
 */
@Component
public class BuildInfoLogger {

    private static final Logger log = LoggerFactory.getLogger(BuildInfoLogger.class);

    private final BuildInfoService buildInfoService;

    public BuildInfoLogger(BuildInfoService buildInfoService) {
        this.buildInfoService = buildInfoService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void logBuildInfo() {
        BuildInfo info = buildInfoService.buildInfo();
        log.info("Running version={} commit={} {}={} herokuRelease={}",
            orUnknown(info.version()),
            orUnknown(info.shortCommitId()),
            info.releasedAtIsBuildTime() ? "built" : "released",
            info.releasedAt() == null ? "unknown" : info.releasedAt(),
            orUnknown(info.herokuRelease()));
    }

    private static String orUnknown(String value) {
        return value == null ? "unknown" : value;
    }
}
