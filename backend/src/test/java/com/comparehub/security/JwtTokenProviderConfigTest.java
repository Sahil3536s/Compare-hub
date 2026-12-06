package com.comparehub.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies JwtTokenProvider and application profile configuration require an explicit,
 * sufficiently strong JWT_SECRET in every runtime profile and never fall back to a
 * hardcoded secret or leak the secret value on error.
 */
class JwtTokenProviderConfigTest {

    private final ApplicationContextRunner baseRunner = new ApplicationContextRunner()
            .withBean(JwtTokenProvider.class)
            .withInitializer(ctx -> {
                try {
                    ConfigurableEnvironment env = ctx.getEnvironment();
                    env.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
                    YamlPropertySourceLoader yaml = new YamlPropertySourceLoader();
                    yaml.load("appYml", new ClassPathResource("application.yml"))
                            .forEach(ps -> env.getPropertySources().addLast(ps));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });

    @Test
    void startupFailsSafelyWhenJwtSecretIsMissingInDefaultConfiguration() {
        baseRunner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure().getMessage()).doesNotContain("404E63526655");
        });
    }

    @Test
    void startupFailsSafelyWhenJwtSecretIsMissingInDevAndProdProfiles() {
        for (String profile : new String[]{"dev", "prod"}) {
            new ApplicationContextRunner()
                    .withBean(JwtTokenProvider.class)
                    .withInitializer(ctx -> {
                        try {
                            ConfigurableEnvironment env = ctx.getEnvironment();
                            YamlPropertySourceLoader yaml = new YamlPropertySourceLoader();
                            yaml.load("profileYml", new ClassPathResource("application-" + profile + ".yml"))
                                    .forEach(ps -> env.getPropertySources().addLast(ps));
                            env.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .run(context -> {
                        assertThat(context).hasFailed();
                        assertThat(context.getStartupFailure().getMessage()).doesNotContain("404E63526655");
                    });
        }
    }

    @Test
    void startupFailsSafelyWhenJwtSecretIsBlankOrTooShortWithoutLeakingSecret() {
        baseRunner.withPropertyValues("JWT_SECRET=   ").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseMessage("Missing required JWT signing secret (app.jwt.secret / JWT_SECRET).");
        });

        String weakSecret = "too-short-secret-value";
        baseRunner.withPropertyValues("JWT_SECRET=" + weakSecret).run(context -> {
            assertThat(context).hasFailed();
            Throwable root = context.getStartupFailure();
            StringBuilder messages = new StringBuilder();
            while (root != null) {
                if (root.getMessage() != null) {
                    messages.append(root.getMessage()).append('\n');
                }
                root = root.getCause();
            }
            assertThat(messages.toString())
                    .contains("at least 32 bytes")
                    .doesNotContain(weakSecret);
        });
    }

    @Test
    void startupSucceedsWhenExplicitStrongJwtSecretIsProvidedInEnvironment() {
        String runtimeSecret = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");

        baseRunner.withPropertyValues("JWT_SECRET=" + runtimeSecret).run(context -> {
            assertThat(context).hasNotFailed();
            JwtTokenProvider provider = context.getBean(JwtTokenProvider.class);
            String token = provider.generateTokenFromUserIdAndEmail(42L, "dev@example.com", "Dev User");
            assertThat(provider.validateToken(token)).isTrue();
            assertThat(provider.getUserIdFromJWT(token)).isEqualTo(42L);
        });
    }
}
