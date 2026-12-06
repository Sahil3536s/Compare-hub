package com.comparehub.config;

import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtAuthenticationFilter;
import com.comparehub.security.RateLimitingFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService customUserDetailsService;
    private final JwtAuthenticationEntryPoint unauthorizedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RateLimitingFilter rateLimitingFilter;

    @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000}")
    private String allowedOrigins;

    private Environment environment;

    @Autowired(required = false)
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    private boolean isDevProfileActive() {
        return environment != null && environment.acceptsProfiles(Profiles.of("dev"));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12); // BCrypt strength factor 12
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(customUserDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .exceptionHandling(exception -> exception.authenticationEntryPoint(unauthorizedHandler))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Hardened Secure HTTP Response Headers
                .headers(headers -> headers
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny) // Clickjacking protection
                        .contentTypeOptions(Customizer.withDefaults()) // Prevent MIME-type sniffing
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000)) // Force HTTPS in production (1 year)
                        .referrerPolicy(referrer -> referrer
                                .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives("default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https:; font-src 'self' data:; connect-src 'self' http://localhost:8080 http://localhost:5173; frame-ancestors 'none';"))
                )
                .authorizeHttpRequests(auth -> {
                        // Public Endpoints & Exploration Services
                        auth.requestMatchers("/api/auth/register", "/api/auth/login").permitAll()
                            .requestMatchers("/api/auth/verify-email", "/api/auth/verify-email/request", "/api/auth/unsubscribe").permitAll()
                            .requestMatchers("/api/health").permitAll()
                            .requestMatchers("/api/search/**").permitAll();

                        // Dev-only diagnostic/seeding endpoints: disabled in non-dev profiles
                        if (isDevProfileActive()) {
                            auth.requestMatchers("/api/test/**").permitAll();
                        } else {
                            auth.requestMatchers("/api/test/**").denyAll();
                        }

                        auth.requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/smartphones/**").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/smartphones/catalogue/sync", "/api/smartphones/catalogue/import").hasAnyRole("ADMIN", "INTERNAL_OPS")
                            .requestMatchers(HttpMethod.GET, "/api/laptops/**").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/laptops/catalogue/sync", "/api/laptops/catalogue/import").hasAnyRole("ADMIN", "INTERNAL_OPS")
                            .requestMatchers(HttpMethod.GET, "/api/providers/**").permitAll()
                            .requestMatchers("/api/flights/**").permitAll()
                            .requestMatchers("/api/location/**").permitAll()
                            .requestMatchers("/api/rides/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/airports/search", "/api/airports/suggest").permitAll()

                            .requestMatchers("/api/recommendations/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/ranking/**").permitAll()
                            .requestMatchers("/api/cart/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/cache/names").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/cache/evict/**", "/api/cache/evict-all").hasAnyRole("ADMIN", "INTERNAL_OPS")
                            .requestMatchers("/api/cache/**").hasAnyRole("ADMIN", "INTERNAL_OPS")
                            .requestMatchers("/api/alternatives/**").permitAll()
                            .requestMatchers("/api/journey/**").permitAll()
                            .requestMatchers("/api/group-travel/**").permitAll()
                            .requestMatchers("/api/optimization/**").permitAll()
                            .requestMatchers("/api/deals/**").permitAll()
                            .requestMatchers("/api/budget/**").permitAll()
                            .requestMatchers("/api/advisor/**").permitAll()
                            .requestMatchers("/api/decision/**").permitAll()
                            .requestMatchers("/api/savings/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/preferences/payment/**").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/alerts/monitor-status").permitAll()
                            // Operational Endpoints
                            .requestMatchers(HttpMethod.POST, "/api/alerts/admin/check-now").hasAnyRole("ADMIN", "INTERNAL_OPS")
                            // Protected Endpoints - Strict User Isolation & Mutation (excludes ROLE_INTERNAL_OPS)
                            .requestMatchers("/api/auth/me", "/api/auth/verify-email/resend", "/api/auth/preferences/**").hasAnyRole("USER", "ADMIN")
                            .requestMatchers(HttpMethod.POST, "/api/ranking/preferences").hasAnyRole("USER", "ADMIN")
                            .requestMatchers(HttpMethod.POST, "/api/preferences/payment").hasAnyRole("USER", "ADMIN")
                            .requestMatchers("/api/alerts/**").hasAnyRole("USER", "ADMIN")
                            .requestMatchers("/api/saved/**").hasAnyRole("USER", "ADMIN")
                            .requestMatchers("/api/history/**").hasAnyRole("USER", "ADMIN")
                            .requestMatchers("/api/dashboard/**").hasAnyRole("USER", "ADMIN")
                            .requestMatchers("/api/notifications/**").hasAnyRole("USER", "ADMIN")
                            // Any other request
                            .anyRequest().authenticated();
                })
                .authenticationProvider(authenticationProvider())
                .addFilterBefore(rateLimitingFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .toList();

        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Requested-With", "Origin", "Access-Control-Request-Method", "Access-Control-Request-Headers"));
        configuration.setExposedHeaders(List.of("Authorization", "X-Cache"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
