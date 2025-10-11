package dev.dogeared;

import dev.dogeared.util.EventUtil;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

@SpringBootApplication
@EnableCaching
@ComponentScan(
    basePackages = "dev.dogeared",
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.ASSIGNABLE_TYPE,
        classes = EventUtil.class
    )
)
public class OwaspTop10LlmApplication {

    public static void main(String[] args) {
        SpringApplication.run(OwaspTop10LlmApplication.class, args);
    }
}