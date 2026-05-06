package dev.dogeared.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class JacksonConfig {

    /**
     * Provides a primary ObjectMapper bean configured with all available modules,
     * including JavaTimeModule for Java 8 date/time types (Instant, LocalDateTime, etc.)
     *
     * This ensures consistent JSON serialization/deserialization across the application,
     * particularly for java.time.Instant fields in EventDetails and Completion objects.
     *
     * @return Configured ObjectMapper instance
     */
    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.findAndRegisterModules();
        return mapper;
    }
}