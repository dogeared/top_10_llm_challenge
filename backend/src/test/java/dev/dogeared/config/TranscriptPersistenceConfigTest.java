package dev.dogeared.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.transaction.TransactionManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression guard for a production-only outage: enabling transcripts left the context with no
 * {@code transactionManager}, so every {@code @Transactional} elsewhere (admin RBAC included)
 * blew up with NoSuchBeanDefinitionException at runtime.
 *
 * <p>Cause: Spring Boot's JPA transaction manager is {@code @ConditionalOnMissingBean(
 * TransactionManager.class)}. Publishing ANY TransactionManager bean — even under a distinct
 * name like {@code transcriptTransactionManager} — makes Boot back off entirely. Transcripts are
 * off locally and on in prod, so nothing caught it until the dyno served a request.
 */
class TranscriptPersistenceConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            TransactionAutoConfiguration.class))
        .withUserConfiguration(TranscriptPropertiesConfig.class, TranscriptPersistenceConfig.class)
        .withPropertyValues(
            "spring.datasource.url=jdbc:h2:mem:tx-test;DB_CLOSE_DELAY=-1;MODE=LEGACY",
            "spring.datasource.driver-class-name=org.h2.Driver");

    /** The app registers TranscriptProperties elsewhere; the context runner needs it explicitly. */
    @EnableConfigurationProperties(TranscriptProperties.class)
    static class TranscriptPropertiesConfig {
    }

    @Test
    void jpaTransactionManagerStillExists_whenTranscriptsAreEnabled() {
        runner.withPropertyValues("application.transcripts.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean("transcriptStore");
            // The bean @Transactional resolves by default. Its absence is the whole bug.
            assertThat(context).hasBean("transactionManager");
        });
    }

    /**
     * The store still gets its own DataSource-backed transactions — it just must not publish the
     * manager as a bean, or it suppresses Boot's.
     */
    @Test
    void transcriptsDoNotPublishATransactionManagerBean() {
        runner.withPropertyValues("application.transcripts.enabled=true").run(context ->
            assertThat(context.getBeansOfType(TransactionManager.class)).containsOnlyKeys("transactionManager"));
    }

    @Test
    void transcriptBeansAreAbsent_whenDisabled() {
        runner.withPropertyValues("application.transcripts.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean("transcriptStore");
            assertThat(context).hasBean("transactionManager");
        });
    }
}
