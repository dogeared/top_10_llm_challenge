package ratelimit;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisRepositoriesAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.cache.annotation.EnableCaching;

// Minimal bootstrap for the Bucket4j rate-limit integration test. It lives in a
// TOP-LEVEL `ratelimit` package (NOT under dev.dogeared) on purpose: the
// backend's primary test bootstrap (dev.dogeared.TestApplication) does a broad
// dev.dogeared component scan, and two @SpringBootConfiguration classes in one
// scan path make every @SpringBootTest that uses TestApplication fail to load.
// Isolating this app outside that scan keeps the two contexts independent.
//
// Component scanning is narrowed to this package (only the stub controller) so
// the backend's Redis/JWT/event services stay out of the context, and the Redis
// + Security autoconfigurations are excluded so their absent backing services
// don't fail wiring. The bucket4j/cache autoconfigurations still run (they load
// via @EnableAutoConfiguration, not component scan).
//
// @EnableCaching is load-bearing: it activates Spring Boot's JCache (ehcache)
// CacheManager, which is what the SERVLET rate-limit filters resolve their
// `buckets` cache through (see application-ratelimit-enabled.yml).
@SpringBootApplication(
    scanBasePackages = "ratelimit",
    exclude = {
        DataRedisAutoConfiguration.class,
        DataRedisRepositoriesAutoConfiguration.class,
        SecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        UserDetailsServiceAutoConfiguration.class,
        // oauth2-client is on the classpath now (admin console); its default web
        // security chain needs an HttpSecurity bean that this security-less context
        // doesn't have. Exclude it too.
        OAuth2ClientWebSecurityAutoConfiguration.class
    }
)
@EnableCaching
class RateLimitTestApplication {
}
