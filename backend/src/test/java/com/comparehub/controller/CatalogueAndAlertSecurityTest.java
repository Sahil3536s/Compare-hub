package com.comparehub.controller;

import com.comparehub.config.SecurityConfig;
import com.comparehub.model.User;
import com.comparehub.repository.UserRepository;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtAuthenticationFilter;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.security.RateLimitingFilter;
import com.comparehub.security.UserPrincipal;
import com.comparehub.service.LaptopCatalogueService;
import com.comparehub.service.PriceAlertMonitoringService;
import com.comparehub.service.PriceAlertService;
import com.comparehub.service.SmartphoneCatalogueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        SmartphoneController.class,
        LaptopController.class,
        PriceAlertController.class,
        CacheController.class
})
@Import({SecurityConfig.class, JwtAuthenticationEntryPoint.class, JwtAuthenticationFilter.class, RateLimitingFilter.class})
@TestPropertySource(properties = {
        "app.security.admin-emails=admin@comparehub.local",
        "app.security.internal-ops-key=test-ops-secret-key-98765"
})
class CatalogueAndAlertSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RateLimitingFilter rateLimitingFilter;

    @MockBean
    private SmartphoneCatalogueService smartphoneCatalogueService;
    @MockBean
    private LaptopCatalogueService laptopCatalogueService;
    @MockBean
    private PriceAlertService priceAlertService;
    @MockBean
    private PriceAlertMonitoringService monitoringService;
    @MockBean
    private JwtTokenProvider jwtTokenProvider;
    @MockBean
    private CustomUserDetailsService customUserDetailsService;
    @MockBean
    private CacheManager cacheManager;

    @BeforeEach
    void resetRateLimits() {
        rateLimitingFilter.resetCounters();
    }

    private UserPrincipal ordinaryUser(Long id) {
        return new UserPrincipal(
                id, "Regular User", "user" + id + "@example.com", "pw",
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
    }

    private UserPrincipal adminUser() {
        return new UserPrincipal(
                99L, "Admin Ops", "admin@comparehub.local", "pw",
                List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
    }

    @Test
    void publicCatalogueBrowsingAndMonitorStatusRemainAccessible() throws Exception {
        when(smartphoneCatalogueService.getCatalogueSourceStatuses())
                .thenReturn(List.of(Map.of("source", "WIKIDATA", "configured", true)));
        when(laptopCatalogueService.getCatalogueSourceStatuses())
                .thenReturn(List.of(Map.of("source", "WIKIDATA", "configured", true)));
        when(monitoringService.getMonitorStatus()).thenReturn(
                new PriceAlertMonitoringService.MonitorStatus(true, "0 */15 * * * *", false, List.of(), "Unavailable", false, null));

        mockMvc.perform(get("/api/smartphones/sources")).andExpect(status().isOk());
        mockMvc.perform(get("/api/laptops/sources")).andExpect(status().isOk());
        mockMvc.perform(get("/api/alerts/monitor-status")).andExpect(status().isOk());
    }

    @Test
    void catalogueSyncRequiresAdminAndBlocksUnauthenticatedAndOrdinaryUsers() throws Exception {
        mockMvc.perform(post("/api/smartphones/catalogue/sync").param("q", "pixel")
                        .header("X-Forwarded-For", "10.0.1.1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/laptops/catalogue/sync").param("q", "thinkpad")
                        .header("X-Forwarded-For", "10.0.1.2"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/smartphones/catalogue/import")
                        .header("X-Forwarded-For", "10.0.1.3")
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/smartphones/catalogue/sync").param("q", "pixel")
                        .header("X-Forwarded-For", "10.0.2.1")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(5L))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/laptops/catalogue/sync").param("q", "thinkpad")
                        .header("X-Forwarded-For", "10.0.2.2")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(5L))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/laptops/catalogue/import")
                        .header("X-Forwarded-For", "10.0.2.3")
                        .contentType(MediaType.APPLICATION_JSON).content("[]")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(5L))))
                .andExpect(status().isForbidden());

        verify(smartphoneCatalogueService, never()).syncFromExternalSources(any(), anyInt());
        verify(laptopCatalogueService, never()).syncFromExternalSources(any(), anyInt());
    }

    @Test
    void authorizedAdminAndInternalOpsKeyCanSyncCatalogueWithRateLimit() throws Exception {
        when(smartphoneCatalogueService.syncFromExternalSources("pixel", 10))
                .thenReturn(Map.of("fetchedCount", 2, "insertedCount", 2));
        when(laptopCatalogueService.syncFromExternalSources("thinkpad", 10))
                .thenReturn(Map.of("fetchedCount", 1, "insertedCount", 1));

        // Wrong ops key rejected cleanly
        mockMvc.perform(post("/api/smartphones/catalogue/sync").param("q", "pixel")
                        .header("X-Forwarded-For", "10.0.3.1")
                        .header("X-Internal-Ops-Key", "wrong-key"))
                .andExpect(status().isUnauthorized());

        // Authorized internal ops key succeeds
        mockMvc.perform(post("/api/laptops/catalogue/sync").param("q", "thinkpad").param("limit", "10")
                        .header("X-Forwarded-For", "10.0.3.2")
                        .header("X-Internal-Ops-Key", "test-ops-secret-key-98765"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insertedCount").value(1));

        // Authorized admin rate-limit bucket (limit=3/min on 10.0.3.3 -> 4th call returns 429)
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/smartphones/catalogue/sync").param("q", "pixel").param("limit", "10")
                            .header("X-Forwarded-For", "10.0.3.3")
                            .with(SecurityMockMvcRequestPostProcessors.user(adminUser())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.insertedCount").value(2));
        }

        mockMvc.perform(post("/api/smartphones/catalogue/sync").param("q", "pixel").param("limit", "10")
                        .header("X-Forwarded-For", "10.0.3.3")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminUser())))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void ordinaryUserManualAlertCheckIsScopedToOwnUserAndCannotTriggerGlobalMonitoring() throws Exception {
        PriceAlertMonitoringService.MonitorRunSummary summary =
                new PriceAlertMonitoringService.MonitorRunSummary(true, false, 1, 1, 0, 0, 0, 0, 0, "User check", Instant.now());
        when(monitoringService.evaluateAlertsForUser(7L)).thenReturn(summary);
        when(monitoringService.evaluateActiveAlerts()).thenReturn(summary);

        mockMvc.perform(post("/api/alerts/check-now")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/alerts/admin/check-now")).andExpect(status().isUnauthorized());

        // Ordinary user cannot access global admin monitoring endpoint
        mockMvc.perform(post("/api/alerts/admin/check-now")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(7L))))
                .andExpect(status().isForbidden());
        verify(monitoringService, never()).evaluateActiveAlerts();

        // Ordinary user calling /api/alerts/check-now only checks their own userId=7
        mockMvc.perform(post("/api/alerts/check-now")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(7L))))
                .andExpect(status().isOk());
        verify(monitoringService, times(1)).evaluateAlertsForUser(7L);
        verify(monitoringService, never()).evaluateActiveAlerts();

        // Admin can run global check
        mockMvc.perform(post("/api/alerts/admin/check-now")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminUser())))
                .andExpect(status().isOk());
        verify(monitoringService, times(1)).evaluateActiveAlerts();
    }

    @Test
    void alertCheckEndpointIsRateLimitedPerMinute() throws Exception {
        PriceAlertMonitoringService.MonitorRunSummary summary =
                new PriceAlertMonitoringService.MonitorRunSummary(true, false, 0, 0, 0, 0, 0, 0, 0, "Empty", Instant.now());
        when(monitoringService.evaluateAlertsForUser(8L)).thenReturn(summary);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/alerts/check-now")
                            .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(8L))))
                    .andExpect(status().isOk());
        }

        // 6th call within minute hits RateLimitingFilter (ALERT_CHECK_LIMIT_PER_MINUTE=5)
        mockMvc.perform(post("/api/alerts/check-now")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(8L))))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void customUserDetailsServiceAssignsAdminRoleOnlyToConfiguredAdminEmails() {
        UserRepository userRepository = mock(UserRepository.class);
        User admin = User.builder().id(1L).name("Admin").email("admin@comparehub.local").passwordHash("pw").build();
        User normal = User.builder().id(2L).name("User").email("user@comparehub.local").passwordHash("pw").build();
        when(userRepository.findByEmail("admin@comparehub.local")).thenReturn(Optional.of(admin));
        when(userRepository.findByEmail("user@comparehub.local")).thenReturn(Optional.of(normal));

        CustomUserDetailsService svc = new CustomUserDetailsService(userRepository);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "adminEmailsConfig", "admin@comparehub.local");

        UserDetails adminDetails = svc.loadUserByUsername("admin@comparehub.local");
        UserDetails userDetails = svc.loadUserByUsername("user@comparehub.local");

        assertThat(adminDetails.getAuthorities()).extracting("authority")
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
        assertThat(userDetails.getAuthorities()).extracting("authority")
                .containsExactly("ROLE_USER");
    }

    @Test
    void internalOpsKeyIsScopedOnlyToOpsEndpointsAndCannotAccessUserRoutes() throws Exception {
        PriceAlertMonitoringService.MonitorRunSummary summary =
                new PriceAlertMonitoringService.MonitorRunSummary(true, false, 1, 1, 0, 0, 0, 0, 0, "Ops check", Instant.now());
        when(monitoringService.evaluateActiveAlerts()).thenReturn(summary);
        when(cacheManager.getCacheNames()).thenReturn(List.of("products"));

        // User-scoped alert routes must reject X-Internal-Ops-Key (neither allowed path nor ROLE_USER)
        mockMvc.perform(get("/api/alerts")
                        .header("X-Forwarded-For", "10.0.4.1")
                        .header("X-Internal-Ops-Key", "test-ops-secret-key-98765"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/alerts/check-now")
                        .header("X-Forwarded-For", "10.0.4.2")
                        .header("X-Internal-Ops-Key", "test-ops-secret-key-98765"))
                .andExpect(status().isUnauthorized());
        verify(monitoringService, never()).evaluateAlertsForUser(any());

        // Designated ops POST endpoints succeed with valid X-Internal-Ops-Key
        mockMvc.perform(post("/api/alerts/admin/check-now")
                        .header("X-Forwarded-For", "10.0.4.3")
                        .header("X-Internal-Ops-Key", "test-ops-secret-key-98765"))
                .andExpect(status().isOk());
        verify(monitoringService, times(1)).evaluateActiveAlerts();

        mockMvc.perform(post("/api/cache/evict-all")
                        .header("X-Forwarded-For", "10.0.4.4")
                        .header("X-Internal-Ops-Key", "test-ops-secret-key-98765"))
                .andExpect(status().isOk());
    }

    @Test
    void cacheEvictionRequiresAdminOrInternalOpsWhileCacheNamesRemainsPublic() throws Exception {
        when(cacheManager.getCacheNames()).thenReturn(List.of("products"));
        when(cacheManager.getCache("products")).thenReturn(mock(Cache.class));

        mockMvc.perform(get("/api/cache/names")).andExpect(status().isOk());

        mockMvc.perform(post("/api/cache/evict-all")
                        .header("X-Forwarded-For", "10.0.5.1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/cache/evict-all")
                        .header("X-Forwarded-For", "10.0.5.2")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(11L))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/cache/evict/products")
                        .header("X-Forwarded-For", "10.0.5.3")
                        .with(SecurityMockMvcRequestPostProcessors.user(ordinaryUser(11L))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/cache/evict-all")
                        .header("X-Forwarded-For", "10.0.5.4")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminUser())))
                .andExpect(status().isOk());
    }

    @Test
    void blankConfiguredInternalOpsKeyNeverAuthenticates() throws Exception {
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenProvider, customUserDetailsService);
        ReflectionTestUtils.setField(filter, "internalOpsKey", "   ");

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/smartphones/catalogue/sync");
        req.addHeader("X-Internal-Ops-Key", "   ");
        MockHttpServletResponse res = new MockHttpServletResponse();

        SecurityContextHolder.clearContext();
        try {
            filter.doFilter(req, res, new MockFilterChain());
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
