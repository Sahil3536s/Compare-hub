package com.comparehub.controller;

import com.comparehub.config.SecurityConfig;
import com.comparehub.exception.BadRequestException;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtAuthenticationFilter;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.security.UserPrincipal;
import com.comparehub.service.AuthService;
import com.comparehub.service.EmailVerificationService;
import com.comparehub.service.PriceAlertMonitoringService;
import com.comparehub.service.PriceAlertService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, PriceAlertController.class})
@Import({SecurityConfig.class, JwtAuthenticationEntryPoint.class, JwtAuthenticationFilter.class})
class EmailVerificationSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthService authService;
    @MockBean
    private EmailVerificationService emailVerificationService;
    @MockBean
    private PriceAlertService priceAlertService;
    @MockBean
    private PriceAlertMonitoringService priceAlertMonitoringService;
    @MockBean
    private JwtTokenProvider jwtTokenProvider;
    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    private UserPrincipal userPrincipal(Long id) {
        return new UserPrincipal(
                id,
                "User " + id,
                "user" + id + "@example.com",
                "pw",
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
    }

    @Test
    void unauthenticatedRequestsToPreferencesResendAndAlertsAreRejected() throws Exception {
        mockMvc.perform(get("/api/auth/preferences"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/auth/preferences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emailAlertsConsent\":true}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/verify-email/resend"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/preferences/unsubscribe"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/alerts"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/alerts/99"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicVerificationAndUnsubscribeEndpointsDoNotRequireJwt() throws Exception {
        when(emailVerificationService.requestVerificationByEmail("nobody@example.com"))
                .thenReturn(Map.of("status", "ACCEPTED", "message", "Processed uniformly."));

        mockMvc.perform(post("/api/auth/verify-email/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        when(emailVerificationService.inspectVerificationToken("valid-tok"))
                .thenReturn(Map.of("valid", true, "requiresConfirmation", true));
        when(emailVerificationService.verifyToken("expired-token"))
                .thenThrow(new BadRequestException("This verification token has expired."));

        mockMvc.perform(get("/api/auth/verify-email").param("token", "valid-tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiresConfirmation").value(true));

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"expired-token\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This verification token has expired."));

        when(emailVerificationService.inspectUnsubscribeToken("valid-unsub"))
                .thenReturn(Map.of("valid", true, "requiresConfirmation", true));
        when(emailVerificationService.unsubscribeByToken("valid-unsub"))
                .thenReturn(Map.of("unsubscribed", true));

        // GET /api/auth/unsubscribe must be safe for link scanners and never mutate state
        mockMvc.perform(get("/api/auth/unsubscribe").param("token", "valid-unsub"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiresConfirmation").value(true));
        org.mockito.Mockito.verify(emailVerificationService, org.mockito.Mockito.never())
                .unsubscribeByToken(org.mockito.ArgumentMatchers.anyString());

        // POST /api/auth/unsubscribe performs confirmed unsubscribe
        mockMvc.perform(post("/api/auth/unsubscribe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"valid-unsub\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unsubscribed").value(true));
    }

    @Test
    void authenticatedCrossUserAlertModificationIsBlockedWithNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Price alert not found with id: 777 for user: 2"))
                .when(priceAlertService).deleteAlert(2L, 777L);
        doThrow(new ResourceNotFoundException("Price alert not found with id: 777 for user: 2"))
                .when(priceAlertService).toggleAlertStatus(eq(2L), eq(777L), anyBoolean());

        mockMvc.perform(delete("/api/alerts/777")
                        .with(SecurityMockMvcRequestPostProcessors.user(userPrincipal(2L))))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/alerts/777/status")
                        .param("active", "false")
                        .with(SecurityMockMvcRequestPostProcessors.user(userPrincipal(2L))))
                .andExpect(status().isNotFound());
    }
}
