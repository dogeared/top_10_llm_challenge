package dev.dogeared.event;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the full Flyway set (V1..V4) against a real Postgres and asserts the events schema —
 * the columns, the FK cascade, and the composite PK — which the H2 EventStoreTest can't validate
 * (it uses the Hibernate-generated schema, not this DDL).
 */
@Testcontainers
class EventsMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>(DockerImageName.parse("postgres:17-alpine"));

    static HikariDataSource dataSource;
    static JdbcClient jdbc;

    @BeforeAll
    static void migrate() {
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(POSTGRES.getJdbcUrl());
        dataSource.setUsername(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(dataSource);
    }

    @AfterAll
    static void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @Test
    void createsEventsTableWithExpectedColumns() {
        List<String> columns = jdbc.sql(
                "SELECT column_name FROM information_schema.columns WHERE table_name = 'events'")
            .query(String.class).list();
        assertThat(columns).contains(
            "name", "max_prizes", "claimed_prizes", "start_date", "end_date",
            "timezone", "custom_domain",
            "terms_and_conditions_url", "support_url", "leaderboard_qr_code", "leaderboard_refresh",
            "public_machine_mode", "max_level", "capture_transcripts", "transcript_exposure", "chatbot_theme",
            "created_at", "updated_at");
        // V5 moved the claim window onto the currency; the event-level pair must be gone, or the
        // Hibernate-generated H2 schema and this DDL would no longer match field-for-field.
        assertThat(columns).doesNotContain("prize_claim_start_date", "prize_claim_end_date");
    }

    @Test
    void createsEventCurrenciesWithCompositeKey() {
        List<String> columns = jdbc.sql(
                "SELECT column_name FROM information_schema.columns WHERE table_name = 'event_currencies'")
            .query(String.class).list();
        assertThat(columns).contains(
            "event_name", "code", "egifter_product_id", "prize_value", "culture", "regions",
            "claim_start_date", "claim_end_date");
    }

    @Test
    void deletingAnEventCascadesToItsCurrencies() {
        jdbc.sql("INSERT INTO events (name, claimed_prizes) VALUES ('acme', 0)").update();
        jdbc.sql("INSERT INTO event_currencies (event_name, code, prize_value) VALUES ('acme', 'USD', 15)")
            .update();

        jdbc.sql("DELETE FROM events WHERE name = 'acme'").update();

        Long orphans = jdbc.sql("SELECT count(*) FROM event_currencies WHERE event_name = 'acme'")
            .query(Long.class).single();
        assertThat(orphans).isZero();
    }

    @Test
    void currencyForeignKeyRejectsAnUnknownEvent() {
        assertThatThrownBy(() -> jdbc.sql(
                "INSERT INTO event_currencies (event_name, code) VALUES ('ghost', 'USD')").update())
            .hasMessageContaining("foreign key");
    }
}
