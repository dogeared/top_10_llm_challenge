package dev.dogeared;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
public class OwaspTop10LlmApplication {

    public static void main(String[] args) {
        SpringApplication.run(OwaspTop10LlmApplication.class, args);
    }
}