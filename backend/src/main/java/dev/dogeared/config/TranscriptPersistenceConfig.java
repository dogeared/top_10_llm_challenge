package dev.dogeared.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.dogeared.service.JdbcTranscriptStore;
import dev.dogeared.service.TranscriptStore;
import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * Wires the transcript datasource by hand, ONLY when
 * {@code application.transcripts.enabled=true}. We avoid spring-boot-starter-jdbc
 * so no {@code DataSourceAutoConfiguration} lands on the classpath — with the
 * feature off (the default), the app boots with no datasource, exactly as before.
 *
 * <p>On Heroku, point {@code application.transcripts.datasource.url} at the
 * buildpack-provided {@code JDBC_DATABASE_URL}. Flyway migrates on startup.
 */
@Configuration
@ConditionalOnProperty(prefix = "application.transcripts", name = "enabled", havingValue = "true")
public class TranscriptPersistenceConfig {

    @Bean
    public DataSource transcriptDataSource(TranscriptProperties props) {
        TranscriptProperties.Datasource ds = props.getDatasource();
        if (ds.getUrl() == null || ds.getUrl().isBlank()) {
            throw new IllegalStateException(
                "application.transcripts.enabled=true but application.transcripts.datasource.url is not set");
        }
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(ds.getUrl());
        if (ds.getUsername() != null && !ds.getUsername().isBlank()) {
            cfg.setUsername(ds.getUsername());
        }
        if (ds.getPassword() != null && !ds.getPassword().isBlank()) {
            cfg.setPassword(ds.getPassword());
        }
        cfg.setMaximumPoolSize(ds.getMaxPoolSize());
        cfg.setPoolName("transcript-pool");
        return new HikariDataSource(cfg);
    }

    // Migrate at bean-creation time; the store @DependsOn this so schema exists
    // before the first query.
    @Bean
    public Flyway transcriptFlyway(DataSource transcriptDataSource) {
        Flyway flyway = Flyway.configure()
            .dataSource(transcriptDataSource)
            .locations("classpath:db/migration")
            .load();
        flyway.migrate();
        return flyway;
    }

    @Bean
    public JdbcClient transcriptJdbcClient(DataSource transcriptDataSource) {
        return JdbcClient.create(transcriptDataSource);
    }

    @Bean
    public PlatformTransactionManager transcriptTransactionManager(DataSource transcriptDataSource) {
        return new DataSourceTransactionManager(transcriptDataSource);
    }

    @Bean
    @DependsOn("transcriptFlyway")
    public TranscriptStore transcriptStore(JdbcClient transcriptJdbcClient,
                                           PlatformTransactionManager transcriptTransactionManager,
                                           TranscriptProperties props) {
        return new JdbcTranscriptStore(
            transcriptJdbcClient, new TransactionTemplate(transcriptTransactionManager), props);
    }
}
