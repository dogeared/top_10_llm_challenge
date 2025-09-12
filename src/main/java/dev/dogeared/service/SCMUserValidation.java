package dev.dogeared.service;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public interface SCMUserValidation {

    enum SupportedSCM {
        GITHUB,
        GITLAB,
        BITBUCKET
    }

    Map<SupportedSCM, SCMUserValidation> instances = new HashMap<>();

    List<Pattern> getSCMPatterns();
    boolean isAccountOldEnough(String username, int minimumDays);
    String fetchContent(String urlString, int maxBytes) throws IOException;

    default String extractUsernameFromUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("URL cannot be null or empty");
        }

        for (Pattern pattern : getSCMPatterns()) {
            var matcher = pattern.matcher(url);
            if (matcher.find() && matcher.groupCount() >= 1) {
                return matcher.group(1);
            }
        }

        throw new IllegalArgumentException("Could not extract username from URL: " + url);
    }

    static SupportedSCM determineSCMProvider(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("URL cannot be null or empty");
        }

        try {
            URL scmUrl = new URL(url);
            String host = scmUrl.getHost();
            if (host.contains("github.com") || host.contains("raw.githubusercontent.com")) {
                return SupportedSCM.GITHUB;
            } else if (host.contains("gitlab.com")) {
                return SupportedSCM.GITLAB;
            } else if (host.contains("bitbucket.org")) {
                return SupportedSCM.BITBUCKET;
            }
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("Invalid URL format: " + url, e);
        }

        throw new IllegalArgumentException("Could not determine SCM from URL: " + url);
    }
}
