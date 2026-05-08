package dev.dogeared.challenge.chatbot.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Spring Boot's welcome-page handler only auto-serves index.html at "/", not for
// arbitrary sub-directories under classpath:/static/. /chatbot/ wouldn't otherwise
// resolve to /chatbot/index.html, and /chatbot (no slash) wouldn't resolve at all.
// These two view controllers cover both URLs without needing a Thymeleaf engine.
@Configuration
public class ChatbotWebConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/chatbot/").setViewName("forward:/chatbot/index.html");
        registry.addRedirectViewController("/chatbot", "/chatbot/");
    }
}
