package dev.dogeared.admin.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Refuses to start if the Vaadin servlet is not mapped exactly where the admin security chain
 * expects it.
 *
 * <p>{@link AdminSecurityConfig} scopes its filter chain with a hardcoded
 * {@code securityMatcher("/admin", "/admin/**", ...)}. If {@code vaadin.url-mapping} is anything
 * else, the console mounts on a path that chain does not match — and requests fall through to the
 * catch-all permitAll chain in {@code WebSecurityConfig}. That is an <b>unauthenticated admin
 * console</b>, not merely a broken one.
 *
 * <p>Vaadin's default mapping is {@code /*}, which is exactly what you get when the property is
 * missing — and it ALSO mounts the console at the root, where it contends with
 * {@code DispatcherServlet} for the public challenge site. Neither failure announces itself in the
 * logs, and the property lives only in {@code application.yml}, which is gitignored and not
 * deployed (production is configured from Heroku config vars). It has already gone missing in
 * production once. Fail loudly at boot instead.
 */
@Configuration
public class VaadinMappingGuard {

    /** The one mapping AdminSecurityConfig's securityMatcher actually covers. */
    static final String REQUIRED_URL_MAPPING = "/admin/*";

    // Default mirrors Vaadin's own (VaadinConfigurationProperties): absent property == "/*".
    private final String urlMapping;

    VaadinMappingGuard(@Value("${vaadin.url-mapping:/*}") String urlMapping) {
        this.urlMapping = urlMapping;
    }

    @PostConstruct
    void verifyMapping() {
        verify(urlMapping);
    }

    static void verify(String urlMapping) {
        String actual = urlMapping == null ? "" : urlMapping.trim();
        if (REQUIRED_URL_MAPPING.equals(actual)) {
            return;
        }
        throw new IllegalStateException("""
            vaadin.url-mapping must be "%s" but was "%s".

            AdminSecurityConfig matches /admin and /admin/**. On any other mapping the console
            falls through to the permitAll chain, i.e. it is served WITHOUT AUTHENTICATION.
            The Vaadin default ("/*") also mounts it at the root, where it contends with
            DispatcherServlet for the public challenge site.

            Set it. On Heroku (application.yml is gitignored and is NOT deployed):
              heroku config:set VAADIN_URL_MAPPING='%s' -a <app>
            """.formatted(REQUIRED_URL_MAPPING, actual, REQUIRED_URL_MAPPING));
    }
}
