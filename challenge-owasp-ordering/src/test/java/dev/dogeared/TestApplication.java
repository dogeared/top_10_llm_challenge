package dev.dogeared;

import dev.dogeared.config.RedisTestContainerConfig;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@EnableCaching
@Import(RedisTestContainerConfig.class)
class TestApplication {}
