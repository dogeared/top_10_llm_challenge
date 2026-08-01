package dev.dogeared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Where the admin console's Build info pane points its links.
 *
 * <p>Only the repository URL is configurable; the version, commit, and timestamps come from the
 * build itself and from Heroku's dyno-metadata vars (see
 * {@code dev.dogeared.admin.service.BuildInfoService}). Override with {@code BUILD_INFO_REPOSITORY_URL}
 * if the repo ever moves or a fork wants its own links.
 */
@Component
@ConfigurationProperties(prefix = "build-info")
public class BuildInfoProperties {

    private String repositoryUrl = "https://github.com/dogeared/top_10_llm_challenge";

    /** Trailing slashes stripped so link building can assume a bare base. */
    public String getRepositoryUrl() {
        if (repositoryUrl == null || repositoryUrl.isBlank()) {
            return null;
        }
        String trimmed = repositoryUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    public void setRepositoryUrl(String repositoryUrl) {
        this.repositoryUrl = repositoryUrl;
    }
}
