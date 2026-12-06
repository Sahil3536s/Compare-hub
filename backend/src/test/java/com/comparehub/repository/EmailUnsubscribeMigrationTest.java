package com.comparehub.repository;

import com.comparehub.model.EmailUnsubscribeToken;
import com.comparehub.model.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Validates V16__email_unsubscribe_tokens.sql schema DDL, non-destructive migration
 * from users.unsubscribe_token_hash, JPA mapping, and bounded batch cleanup on an
 * isolated in-memory H2 PostgreSQL-mode database without touching persistent Postgres.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:unsub_migration_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.flyway.enabled=false"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EmailUnsubscribeMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private EmailUnsubscribeTokenRepository unsubscribeTokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void v16MigrationCreatesTableMigratesLegacyHashesAndSupportsJpaAndCleanup() throws Exception {
        // 1. Bootstrap minimal prerequisite users table reflecting V1 + V15 columns
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id BIGSERIAL PRIMARY KEY,
                    name VARCHAR(120) NOT NULL,
                    email VARCHAR(255) NOT NULL UNIQUE,
                    password_hash VARCHAR(255) NOT NULL,
                    email_alerts_consent BOOLEAN NOT NULL DEFAULT FALSE,
                    push_alerts_consent BOOLEAN NOT NULL DEFAULT FALSE,
                    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
                    email_verified_at TIMESTAMP WITH TIME ZONE,
                    last_verification_sent_at TIMESTAMP WITH TIME ZONE,
                    verification_send_count_hour INTEGER NOT NULL DEFAULT 0,
                    verification_window_start TIMESTAMP WITH TIME ZONE,
                    unsubscribe_token_hash VARCHAR(64),
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);

        String legacyHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        jdbcTemplate.update(
                "INSERT INTO users (name, email, password_hash, email_verified, email_alerts_consent, unsubscribe_token_hash) VALUES (?, ?, ?, TRUE, TRUE, ?)",
                "Legacy User", "legacy@example.com", "pw-hash", legacyHash);

        // 2. Execute V16__email_unsubscribe_tokens.sql statements verbatim
        String migrationSql = new ClassPathResource("db/migration/V16__email_unsubscribe_tokens.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        for (String statement : migrationSql.split(";")) {
            String trimmed = statement.trim();
            if (!trimmed.isEmpty()) {
                jdbcTemplate.execute(trimmed);
            }
        }

        // Verify legacy hash migrated non-destructively (exists in BOTH users and email_unsubscribe_tokens)
        Optional<EmailUnsubscribeToken> migrated = unsubscribeTokenRepository.findByTokenHash(legacyHash);
        assertThat(migrated).isPresent();
        assertThat(migrated.get().getStatus()).isEqualTo(EmailUnsubscribeToken.STATUS_ACTIVE);
        assertThat(migrated.get().getExpiresAt()).isAfter(Instant.now().plus(80, ChronoUnit.DAYS));

        User legacyUser = userRepository.findByEmail("legacy@example.com").orElseThrow();
        assertThat(legacyUser.getUnsubscribeTokenHash()).isEqualTo(legacyHash);

        // 3. Persist multiple tokens for same user + expired/settled tokens and verify cleanup
        Instant now = Instant.now();
        unsubscribeTokenRepository.save(EmailUnsubscribeToken.builder()
                .user(legacyUser)
                .tokenHash("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
                .status(EmailUnsubscribeToken.STATUS_ACTIVE)
                .expiresAt(now.plus(30, ChronoUnit.DAYS))
                .build());
        unsubscribeTokenRepository.save(EmailUnsubscribeToken.builder()
                .user(legacyUser)
                .tokenHash("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")
                .status(EmailUnsubscribeToken.STATUS_ACTIVE)
                .expiresAt(now.minus(1, ChronoUnit.DAYS))
                .build());
        unsubscribeTokenRepository.save(EmailUnsubscribeToken.builder()
                .user(legacyUser)
                .tokenHash("cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc")
                .status(EmailUnsubscribeToken.STATUS_REVOKED)
                .expiresAt(now.plus(10, ChronoUnit.DAYS))
                .revokedAt(now.minus(45, ChronoUnit.DAYS))
                .build());

        entityManager.flush();
        entityManager.clear();

        assertThat(unsubscribeTokenRepository.countByUserIdAndStatusAndExpiresAtAfter(
                legacyUser.getId(), EmailUnsubscribeToken.STATUS_ACTIVE, now)).isEqualTo(2);

        int deleted = unsubscribeTokenRepository.deleteExpiredOrSettledBatch(
                now, now.minus(30, ChronoUnit.DAYS), 100);
        entityManager.flush();
        entityManager.clear();

        assertThat(deleted).isEqualTo(2);
        assertThat(unsubscribeTokenRepository.findByTokenHash(legacyHash)).isPresent();
        assertThat(unsubscribeTokenRepository.findByTokenHash("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")).isPresent();
        assertThat(unsubscribeTokenRepository.findByTokenHash("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")).isEmpty();
        assertThat(unsubscribeTokenRepository.findByTokenHash("cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc")).isEmpty();
    }
}
