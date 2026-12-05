package com.comparehub.service;

import com.comparehub.exception.BadRequestException;
import com.comparehub.model.EmailUnsubscribeToken;
import com.comparehub.model.User;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.repository.EmailUnsubscribeTokenRepository;
import com.comparehub.repository.EmailVerificationTokenRepository;
import com.comparehub.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/**
 * Concurrency and transactional-atomicity integration test for EmailVerificationService.unsubscribeByToken.
 * Uses real Spring JPA transactions + connection pool (no outer test transaction).
 * Connects to a disposable PostgreSQL instance when -Dpg.url is provided, otherwise runs
 * identically against an isolated H2 PostgreSQL-mode database.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(EmailVerificationService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EmailUnsubscribePostgresConcurrencyTest {

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        String pgUrl = System.getProperty("pg.url");
        if (pgUrl != null && !pgUrl.isBlank()) {
            registry.add("spring.datasource.url", () -> pgUrl);
            registry.add("spring.datasource.username", () -> System.getProperty("pg.user", "audit"));
            registry.add("spring.datasource.password", () -> System.getProperty("pg.password", "audit"));
            registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
            registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
            registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        } else {
            registry.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:unsub_conc_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            registry.add("spring.datasource.username", () -> "sa");
            registry.add("spring.datasource.password", () -> "");
            registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.H2Dialect");
            registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.H2Dialect");
        }
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        registry.add("spring.flyway.enabled", () -> "false");
    }

    @Autowired
    private EmailVerificationService emailVerificationService;

    @Autowired
    private EmailUnsubscribeTokenRepository unsubscribeTokenRepository;

    @SpyBean
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private EmailVerificationTokenRepository verificationTokenRepository;

    @MockBean
    private EmailNotificationChannel emailNotificationChannel;

    @BeforeEach
    void ensureSchema() throws Exception {
        String pgUrl = System.getProperty("pg.url");
        if (pgUrl == null || pgUrl.isBlank()) {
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
            String migrationSql = new ClassPathResource("db/migration/V16__email_unsubscribe_tokens.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
            for (String stmt : migrationSql.split(";")) {
                String trimmed = stmt.trim();
                if (!trimmed.isEmpty()) {
                    jdbcTemplate.execute(trimmed);
                }
            }
        }
        reset(userRepository);
    }

    private User createConsentedUser(String emailPrefix, String legacyHash) {
        User user = User.builder()
                .name("Test " + emailPrefix)
                .email(emailPrefix + "-" + UUID.randomUUID() + "@example.com")
                .passwordHash("pw-hash")
                .emailVerified(true)
                .emailAlertsConsent(true)
                .pushAlertsConsent(true)
                .unsubscribeTokenHash(legacyHash)
                .build();
        return userRepository.saveAndFlush(user);
    }

    @Test
    void onlyOneOfTwoSimultaneousTransactionsConsumesSameToken() throws Exception {
        User userA = createConsentedUser("concA", null);
        User userB = createConsentedUser("concB", null);

        EmailVerificationService.PreparedUnsubscribeLink link =
                emailVerificationService.persistUnsubscribeLinkBeforeSend(userA);

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> task = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                emailVerificationService.unsubscribeByToken(link.rawToken());
                return true;
            };
            Future<Boolean> f1 = pool.submit(task);
            Future<Boolean> f2 = pool.submit(task);

            int successes = 0;
            int rejections = 0;
            List<Throwable> errors = new ArrayList<>();
            for (Future<Boolean> f : List.of(f1, f2)) {
                try {
                    if (Boolean.TRUE.equals(f.get(10, TimeUnit.SECONDS))) {
                        successes++;
                    }
                } catch (ExecutionException ex) {
                    if (ex.getCause() instanceof BadRequestException) {
                        rejections++;
                    } else {
                        errors.add(ex.getCause());
                    }
                }
            }

            assertThat(errors).isEmpty();
            assertThat(successes).isEqualTo(1);
            assertThat(rejections).isEqualTo(1);

            EmailUnsubscribeToken persistedToken = unsubscribeTokenRepository
                    .findByTokenHash(link.tokenHash()).orElseThrow();
            assertThat(persistedToken.getStatus()).isEqualTo(EmailUnsubscribeToken.STATUS_USED);
            assertThat(persistedToken.getUsedAt()).isNotNull();

            User updatedA = userRepository.findById(userA.getId()).orElseThrow();
            assertThat(updatedA.getEmailAlertsConsent()).isFalse();
            assertThat(updatedA.getPushAlertsConsent()).isFalse();

            // Cross-user isolation: userB remains untouched
            User untouchedB = userRepository.findById(userB.getId()).orElseThrow();
            assertThat(untouchedB.getEmailAlertsConsent()).isTrue();
            assertThat(untouchedB.getPushAlertsConsent()).isTrue();

            // Third sequential request also rejected
            assertThatThrownBy(() -> emailVerificationService.unsubscribeByToken(link.rawToken()))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("already been used");
        } finally {
            pool.shutdownNow();
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userA.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userB.getId());
        }
    }

    @Test
    void consentUpdateExceptionRollsBackTokenConsumptionAtomically() {
        User user = createConsentedUser("rollback", null);
        EmailVerificationService.PreparedUnsubscribeLink link =
                emailVerificationService.persistUnsubscribeLinkBeforeSend(user);

        try {
            doThrow(new DataIntegrityViolationException("Simulated consent write failure"))
                    .when(userRepository).save(argThat(u -> u != null && user.getId().equals(u.getId())));

            assertThatThrownBy(() -> emailVerificationService.unsubscribeByToken(link.rawToken()))
                    .isInstanceOf(DataIntegrityViolationException.class);

            reset(userRepository);

            // Token must NOT be stuck USED and consent must still be TRUE
            EmailUnsubscribeToken afterFailure = unsubscribeTokenRepository
                    .findByTokenHash(link.tokenHash()).orElseThrow();
            assertThat(afterFailure.getStatus()).isEqualTo(EmailUnsubscribeToken.STATUS_ACTIVE);
            assertThat(afterFailure.getUsedAt()).isNull();

            User unchangedUser = userRepository.findById(user.getId()).orElseThrow();
            assertThat(unchangedUser.getEmailAlertsConsent()).isTrue();
            assertThat(unchangedUser.getPushAlertsConsent()).isTrue();

            // Subsequent valid attempt succeeds once
            Map<String, Object> ok = emailVerificationService.unsubscribeByToken(link.rawToken());
            assertThat(ok.get("unsubscribed")).isEqualTo(true);
            assertThat(unsubscribeTokenRepository.findByTokenHash(link.tokenHash()).orElseThrow().getStatus())
                    .isEqualTo(EmailUnsubscribeToken.STATUS_USED);
        } finally {
            reset(userRepository);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId());
        }
    }

    @Test
    void legacyTokenConsumptionIsAtomicUnderSimultaneousRequests() throws Exception {
        String rawLegacy = "legacy-conc-" + UUID.randomUUID();
        String legacyHash = EmailVerificationService.sha256Hex(rawLegacy);
        User user = createConsentedUser("legacyConc", legacyHash);

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> task = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                emailVerificationService.unsubscribeByToken(rawLegacy);
                return true;
            };
            Future<Boolean> f1 = pool.submit(task);
            Future<Boolean> f2 = pool.submit(task);

            int successes = 0;
            int rejections = 0;
            for (Future<Boolean> f : List.of(f1, f2)) {
                try {
                    if (Boolean.TRUE.equals(f.get(10, TimeUnit.SECONDS))) {
                        successes++;
                    }
                } catch (ExecutionException ex) {
                    if (ex.getCause() instanceof BadRequestException) {
                        rejections++;
                    }
                }
            }

            assertThat(successes).isEqualTo(1);
            assertThat(rejections).isEqualTo(1);

            User updated = userRepository.findById(user.getId()).orElseThrow();
            assertThat(updated.getUnsubscribeTokenHash()).isNull();
            assertThat(updated.getEmailAlertsConsent()).isFalse();
            assertThat(updated.getPushAlertsConsent()).isFalse();
        } finally {
            pool.shutdownNow();
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId());
        }
    }
}
