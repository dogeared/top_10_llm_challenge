package dev.dogeared.challenge.chatbot;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisRepositoriesAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;

// Minimal @SpringBootApplication for the static-page integration test.
// Narrows component scanning to the chatbot's web-config package so it doesn't
// pull in ChatbotService / EventService / TokenService (which would drag Redis,
// JWT, and the Bucket4j cache into the test context). With those out of scope,
// we can also exclude the autoconfigurations whose absence would only matter
// to those services. Result: the test only exercises Spring's static resource
// handler + ChatbotWebConfig's view controllers, which is exactly what it
// claims to test.
@SpringBootApplication(
    scanBasePackages = "dev.dogeared.challenge.chatbot.config",
    exclude = {
        DataRedisAutoConfiguration.class,
        DataRedisRepositoriesAutoConfiguration.class,
        SecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        UserDetailsServiceAutoConfiguration.class
    }
)
class ChatbotTestApplication {
}
