package dev.dogeared.service;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class GitlabSCMUserValidationService implements SCMUserValidation {

    public GitlabSCMUserValidationService() {
        instances.put(SupportedSCM.GITLAB, this);
    }

    @Override
    public List<Pattern> getSCMPatterns() {
        return List.of(
            Pattern.compile("https://gitlab\\.com/([^/]+)")
        );
    }

    @Override
    public boolean isAccountOldEnough(String username, int minimumDays) {
        return false;
    }

    @Override
    public String fetchContent(String url, int maxBytes) throws IOException {
        return "";
    }
}
