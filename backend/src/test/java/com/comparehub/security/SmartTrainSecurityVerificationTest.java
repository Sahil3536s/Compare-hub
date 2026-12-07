package com.comparehub.security;

import com.comparehub.config.SecurityConfig;
import com.comparehub.controller.TrainSearchController;
import com.comparehub.provider.impl.BenchmarkTrainDataProvider;
import com.comparehub.service.impl.TrainSearchServiceImpl;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Security and CORS verification test for Smart Train endpoints.
 * Explicitly tests with Spring Security filters enabled (addFilters is NOT set to false).
 */
@WebMvcTest(controllers = TrainSearchController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JwtTokenProvider.class,
        JwtAuthenticationEntryPoint.class,
        RateLimitingFilter.class,
        TrainSearchServiceImpl.class,
        BenchmarkTrainDataProvider.class
})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173,http://localhost:3000,https://comparehub.vercel.app,https://comparehub-app.vercel.app"
})
class SmartTrainSecurityVerificationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    private String validJwtToken;
    private String expiredJwtToken;

    @BeforeEach
    void setUp() {
        // Set up mock user in CustomUserDetailsService
        UserPrincipal principal = new UserPrincipal(
                1L,
                "Pranav Chinnawar",
                "pranav@example.com",
                "hashedpassword",
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        when(customUserDetailsService.loadUserById(1L)).thenReturn(principal);

        // Generate real valid token using application's JwtTokenProvider
        validJwtToken = jwtTokenProvider.generateTokenFromUserIdAndEmail(1L, "pranav@example.com", "Pranav Chinnawar");

        // Generate real expired token signed with the application key
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Date pastExpiry = new Date(System.currentTimeMillis() - 3600000);
        expiredJwtToken = Jwts.builder()
                .subject("1")
                .claim("email", "pranav@example.com")
                .claim("name", "Pranav Chinnawar")
                .issuedAt(new Date(pastExpiry.getTime() - 3600000))
                .expiration(pastExpiry)
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    // ==========================================
    // 1. Unauthenticated Requests (Missing Token)
    // ==========================================

    @Test
    @DisplayName("GET /api/trains/stations without authentication token is rejected with 401 Unauthorized")
    void stations_WithoutToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/trains/stations")
                        .param("q", "Delhi")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    @DisplayName("GET /api/trains/search without authentication token is rejected with 401 Unauthorized")
    void search_WithoutToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    @DisplayName("GET /api/trains/{trainNumber} without authentication token is rejected with 401 Unauthorized")
    void details_WithoutToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/trains/12952")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    // ==========================================
    // 2. Invalid & Expired Tokens
    // ==========================================

    @Test
    @DisplayName("GET /api/trains/search with malformed token is rejected with 401 Unauthorized")
    void search_WithInvalidToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .header("Authorization", "Bearer invalid.malformed.jwt.token")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("GET /api/trains/search with expired token is rejected with 401 Unauthorized")
    void search_WithExpiredToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .header("Authorization", "Bearer " + expiredJwtToken)
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // ==========================================
    // 3. Authenticated Requests (Valid JWT)
    // ==========================================

    @Test
    @DisplayName("GET /api/trains/stations with valid JWT token succeeds with 200 OK")
    void stations_WithValidToken_Returns200() throws Exception {
        mockMvc.perform(get("/api/trains/stations")
                        .header("Authorization", "Bearer " + validJwtToken)
                        .param("q", "Delhi")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("NDLS"));
    }

    @Test
    @DisplayName("GET /api/trains/search with valid JWT token succeeds with 200 OK")
    void search_WithValidToken_Returns200() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .header("Authorization", "Bearer " + validJwtToken)
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTrainsFound").value(2))
                .andExpect(jsonPath("$.trains[0].trainNumber").value("12954"));
    }

    @Test
    @DisplayName("GET /api/trains/{trainNumber} with valid JWT token succeeds with 200 OK")
    void details_WithValidToken_Returns200() throws Exception {
        mockMvc.perform(get("/api/trains/12952")
                        .header("Authorization", "Bearer " + validJwtToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainNumber").value("12952"))
                .andExpect(jsonPath("$.stops").isArray());
    }

    // ==========================================
    // 4. CORS Preflight (OPTIONS) Verification
    // ==========================================

    @Test
    @DisplayName("CORS preflight for localhost:5173 on /api/trains/search is allowed")
    void cors_Localhost5173_Allowed() throws Exception {
        mockMvc.perform(options("/api/trains/search")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("GET")));
    }

    @Test
    @DisplayName("CORS preflight for localhost:3000 on /api/trains/stations is allowed")
    void cors_Localhost3000_Allowed() throws Exception {
        mockMvc.perform(options("/api/trains/stations")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));
    }

    @Test
    @DisplayName("CORS preflight for comparehub.vercel.app on /api/trains/{trainNumber} is allowed")
    void cors_VercelApp_Allowed() throws Exception {
        mockMvc.perform(options("/api/trains/12952")
                        .header(HttpHeaders.ORIGIN, "https://comparehub.vercel.app")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://comparehub.vercel.app"));
    }

    @Test
    @DisplayName("CORS preflight for comparehub-app.vercel.app on /api/trains/search is allowed")
    void cors_VercelAppSubdomain_Allowed() throws Exception {
        mockMvc.perform(options("/api/trains/search")
                        .header(HttpHeaders.ORIGIN, "https://comparehub-app.vercel.app")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://comparehub-app.vercel.app"));
    }

    @Test
    @DisplayName("CORS preflight for unconfigured origin is rejected")
    void cors_UntrustedOrigin_Rejected() throws Exception {
        mockMvc.perform(options("/api/trains/search")
                        .header(HttpHeaders.ORIGIN, "http://untrusted-malicious-site.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
