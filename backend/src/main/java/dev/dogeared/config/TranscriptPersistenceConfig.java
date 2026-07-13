package dev.dogeared.config;

import dev.dogeared.service.JdbcTranscriptStore;
import dev.dogeared.service.TranscriptStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * Chat-transcript store beans, wired ONLY when
 * {@code application.transcripts.enabled=true}.
 *
 * <p>Postgres is now a shared, required datasource (admin RBAC also needs it), so
 * this config no longer builds its own {@code DataSource} or runs its own Flyway —
 * both would clash with Spring Boot's auto-configured {@code DataSource} (ambiguous
 * for JPA) and {@code FlywayAutoConfiguration} (two migrators against one schema).
 * It reuses the shared {@code DataSource}; Flyway auto-config has already created
 * the transcript tables (V1/V2) by the time these beans initialize.
 *
 * <p>The transaction manager here is named {@code transcriptTransactionManager} and
 * is consumed explicitly by the store's {@link TransactionTemplate}, so it never
 * competes with JPA's default {@code transactionManager} for {@code @Transactional}.
 */
@Configuration
@ConditionalOnProperty(prefix = "application.transcripts", name = "enabled", havingValue = "true")
public class TranscriptPersistenceConfig {

    @Bean
    public JdbcClient transcriptJdbcClient(DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }

    @Bean
    public PlatformTransactionManager transcriptTransactionManager(DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean
    public TranscriptStore transcriptStore(JdbcClient transcriptJdbcClient,
                                           PlatformTransactionManager transcriptTransactionManager,
                                           TranscriptProperties props) {
        return new JdbcTranscriptStore(
            transcriptJdbcClient, new TransactionTemplate(transcriptTransactionManager), props);
    }
}
