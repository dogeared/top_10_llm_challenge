package dev.dogeared.admin;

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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the full Flyway migration set (V1..V3) against a real Postgres and asserts
 * the admin RBAC schema + the structural role seed. Validates the actual Postgres
 * SQL (which the H2 full-context tests, using Hibernate-generated schema, don't
 * exercise). No admin is seeded by the migration — the bootstrap admin is inserted
 * per-environment during setup (see the root README), so we assert users is empty.
 */
@Testcontainers
class AdminRbacMigrationTest {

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

        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()
            .migrate();

        jdbc = JdbcClient.create(dataSource);
    }

    @AfterAll
    static void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @Test
    void seedsAdminRole() {
        Long count = jdbc.sql("SELECT count(*) FROM roles WHERE name = 'admin:rw'")
            .query(Long.class).single();
        assertThat(count).isEqualTo(1L);
    }

    @Test
    void seedsNoAdmin() {
        // The bootstrap admin is environment-specific and inserted during setup,
        // not by the migration. A fresh migration must leave zero admins.
        Long users = jdbc.sql("SELECT count(*) FROM users").query(Long.class).single();
        Long grants = jdbc.sql("SELECT count(*) FROM user_roles").query(Long.class).single();
        assertThat(users).isZero();
        assertThat(grants).isZero();
    }
}
