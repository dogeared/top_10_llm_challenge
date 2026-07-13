package dev.dogeared.config;

import dev.dogeared.service.JdbcTranscriptStore;
import dev.dogeared.service.TranscriptStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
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
 * <p>The store's transaction manager is deliberately NOT a bean — see
 * {@link #transcriptStore}. A distinct bean <em>name</em> is not enough to keep it out of
 * JPA's way.
 */
@Configuration
@ConditionalOnProperty(prefix = "application.transcripts", name = "enabled", havingValue = "true")
public class TranscriptPersistenceConfig {

    @Bean
    public JdbcClient transcriptJdbcClient(DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }

    /**
     * The transcript store's transaction manager is built here as a plain object, NOT exposed as
     * a bean. Spring Boot's JPA transaction manager is {@code @ConditionalOnMissingBean(
     * TransactionManager.class)}, so publishing ANY TransactionManager bean — whatever its name —
     * makes Boot back off and leaves the context with no {@code transactionManager} at all. That
     * broke every {@code @Transactional} elsewhere (admin RBAC included) in exactly the
     * environments where transcripts are enabled, and nowhere else.
     */
    @Bean
    public TranscriptStore transcriptStore(JdbcClient transcriptJdbcClient,
                                           DataSource dataSource,
                                           TranscriptProperties props) {
        TransactionTemplate transactions =
            new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        return new JdbcTranscriptStore(transcriptJdbcClient, transactions, props);
    }
}
