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

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V5 moves the prize-claim window from the event onto each of its currencies. The interesting part
 * is the backfill: a live event mid-flight must come out the other side with the same window it was
 * being claimed under, or every in-progress claim would start failing on the deploy.
 *
 * <p>Migrates to V4, seeds an event the old way, then runs V5 — {@link EventsMigrationTest} can't do
 * this, since it applies the whole set before any test can insert pre-V5 rows.
 */
@Testcontainers
class CurrencyClaimWindowMigrationTest {

    private static final Instant CLAIM_START = Instant.parse("2026-03-02T14:00:00Z");
    private static final Instant CLAIM_END = Instant.parse("2026-03-06T22:30:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>(DockerImageName.parse("postgres:17-alpine"));

    static HikariDataSource dataSource;
    static JdbcClient jdbc;

    @BeforeAll
    static void migrateThroughV4ThenSeedThenV5() {
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(POSTGRES.getJdbcUrl());
        dataSource.setUsername(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        jdbc = JdbcClient.create(dataSource);

        flyway("4").migrate();

        // An event as V4 stored it: one window for the whole event, two currencies under it.
        jdbc.sql("INSERT INTO events (name, claimed_prizes, prize_claim_start_date, prize_claim_end_date) "
                + "VALUES ('legacy', 0, ?, ?)")
            .param(utc(CLAIM_START)).param(utc(CLAIM_END)).update();
        jdbc.sql("INSERT INTO event_currencies (event_name, code, prize_value) VALUES ('legacy', 'USD', 15)")
            .update();
        jdbc.sql("INSERT INTO event_currencies (event_name, code, prize_value) VALUES ('legacy', 'EUR', 15)")
            .update();
        // An event with no currencies at all: it had no claimable currency before either, so there
        // is nothing to carry — this exists to prove the backfill doesn't choke on it.
        jdbc.sql("INSERT INTO events (name, claimed_prizes, prize_claim_start_date, prize_claim_end_date) "
                + "VALUES ('no-currencies', 0, ?, ?)")
            .param(utc(CLAIM_START)).param(utc(CLAIM_END)).update();

        flyway(null).migrate();
    }

    /** The pg driver can't bind a bare Instant to TIMESTAMPTZ; hand it an explicit UTC offset. */
    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration");
        if (target != null) {
            config.target(org.flywaydb.core.api.MigrationVersion.fromVersion(target));
        }
        return config.load();
    }

    @AfterAll
    static void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @Test
    void everyCurrencyOfALegacyEventInheritsTheEventWindow() {
        var rows = jdbc.sql("SELECT code, claim_start_date, claim_end_date FROM event_currencies "
                + "WHERE event_name = 'legacy' ORDER BY code")
            .query((rs, n) -> new Object[] {
                rs.getString("code"),
                rs.getObject("claim_start_date", OffsetDateTime.class).toInstant(),
                rs.getObject("claim_end_date", OffsetDateTime.class).toInstant()})
            .list();

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)[0]).isEqualTo("EUR");
        assertThat(rows.get(0)[1]).isEqualTo(CLAIM_START);
        assertThat(rows.get(0)[2]).isEqualTo(CLAIM_END);
        assertThat(rows.get(1)[0]).isEqualTo("USD");
        assertThat(rows.get(1)[1]).isEqualTo(CLAIM_START);
        assertThat(rows.get(1)[2]).isEqualTo(CLAIM_END);
    }

    @Test
    void anEventWithNoCurrenciesSurvivesTheMigration() {
        Long count = jdbc.sql("SELECT count(*) FROM events WHERE name = 'no-currencies'")
            .query(Long.class).single();
        assertThat(count).isEqualTo(1L);
    }

    @Test
    void theEventLevelWindowIsDropped() {
        var columns = jdbc.sql(
                "SELECT column_name FROM information_schema.columns WHERE table_name = 'events'")
            .query(String.class).list();
        assertThat(columns).doesNotContain("prize_claim_start_date", "prize_claim_end_date");
    }
}
