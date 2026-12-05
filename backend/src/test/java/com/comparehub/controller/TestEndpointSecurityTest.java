package com.comparehub.controller;

import com.comparehub.config.SecurityConfig;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtAuthenticationFilter;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.security.RateLimitingFilter;
import com.comparehub.service.DatabaseSeedService;
import com.comparehub.service.PriceAlertService;
import com.comparehub.service.ProductService;
import com.comparehub.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DatabaseTestController.class)
@Import({SecurityConfig.class, JwtAuthenticationEntryPoint.class, JwtAuthenticationFilter.class, RateLimitingFilter.class})
@ActiveProfiles("prod")
class TestEndpointSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext applicationContext;

    @MockBean
    private UserService userService;
    @MockBean
    private ProductService productService;
    @MockBean
    private PriceAlertService priceAlertService;
    @MockBean
    private JwtTokenProvider jwtTokenProvider;
    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void testControllerBeanIsNotRegisteredOutsideDevProfile() {
        assertThat(applicationContext.getBeansOfType(DatabaseTestController.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(DatabaseSeedService.class)).isEmpty();
    }

    @Test
    void anonymousRequestsToTestEndpointsAreRejectedInNonDevProfile() throws Exception {
        mockMvc.perform(get("/api/test/users")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/test/seed")).andExpect(status().isUnauthorized());
        verifyNoInteractions(userService);
    }

    @Test
    @WithMockUser(roles = {"USER", "ADMIN"})
    void evenAuthenticatedRequestsToTestEndpointsAreDeniedInNonDevProfile() throws Exception {
        mockMvc.perform(get("/api/test/users")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/test/seed")).andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }
}
