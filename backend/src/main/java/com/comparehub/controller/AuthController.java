package com.comparehub.controller;

import com.comparehub.dto.AuthResponseDto;
import com.comparehub.dto.AuthUserDto;
import com.comparehub.dto.LoginRequestDto;
import com.comparehub.dto.RegisterRequestDto;
import com.comparehub.security.UserPrincipal;
import com.comparehub.service.AuthService;
import com.comparehub.service.EmailVerificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    private EmailVerificationService emailVerificationService;

    @Autowired(required = false)
    public void setEmailVerificationService(EmailVerificationService emailVerificationService) {
        this.emailVerificationService = emailVerificationService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponseDto> register(@Valid @RequestBody RegisterRequestDto request) {
        AuthResponseDto response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponseDto> login(@Valid @RequestBody LoginRequestDto request) {
        AuthResponseDto response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<AuthUserDto> getCurrentUser(@AuthenticationPrincipal UserPrincipal currentUser) {
        AuthUserDto userDto = authService.getCurrentUser(currentUser);
        return ResponseEntity.ok(userDto);
    }

    @PostMapping("/verify-email/resend")
    public ResponseEntity<?> resendVerification(@AuthenticationPrincipal UserPrincipal currentUser) {
        if (currentUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentication required."));
        }
        return ResponseEntity.ok(emailVerificationService.requestVerificationForUser(currentUser.getId()));
    }

    @PostMapping("/verify-email/request")
    public ResponseEntity<Map<String, Object>> requestVerificationByEmail(@RequestBody(required = false) Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        return ResponseEntity.ok(emailVerificationService.requestVerificationByEmail(email));
    }

    @GetMapping("/verify-email")
    public ResponseEntity<Map<String, Object>> verifyEmailGet(@RequestParam("token") String token) {
        return ResponseEntity.ok(emailVerificationService.inspectVerificationToken(token));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Map<String, Object>> verifyEmailPost(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(emailVerificationService.verifyToken(body != null ? body.get("token") : null));
    }

    @GetMapping("/preferences")
    public ResponseEntity<AuthUserDto> getPreferences(@AuthenticationPrincipal UserPrincipal currentUser) {
        if (currentUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(authService.getCurrentUser(currentUser));
    }

    @PatchMapping("/preferences")
    public ResponseEntity<Map<String, Object>> updatePreferences(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestBody(required = false) Map<String, Boolean> body,
            @RequestParam(value = "emailAlertsConsent", required = false) Boolean emailParam,
            @RequestParam(value = "pushAlertsConsent", required = false) Boolean pushParam) {
        if (currentUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Boolean emailConsent = emailParam != null ? emailParam : (body != null ? body.get("emailAlertsConsent") : null);
        Boolean pushConsent = pushParam != null ? pushParam : (body != null ? body.get("pushAlertsConsent") : null);
        return ResponseEntity.ok(emailVerificationService.updatePreferences(currentUser.getId(), emailConsent, pushConsent));
    }

    @PostMapping("/preferences/unsubscribe")
    public ResponseEntity<Map<String, Object>> unsubscribeAuthenticated(@AuthenticationPrincipal UserPrincipal currentUser) {
        if (currentUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(emailVerificationService.unsubscribeUser(currentUser.getId()));
    }

    @GetMapping("/unsubscribe")
    public ResponseEntity<Map<String, Object>> unsubscribeByTokenGet(@RequestParam("token") String token) {
        return ResponseEntity.ok(emailVerificationService.inspectUnsubscribeToken(token));
    }

    @PostMapping("/unsubscribe")
    public ResponseEntity<Map<String, Object>> unsubscribeByTokenPost(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(emailVerificationService.unsubscribeByToken(body != null ? body.get("token") : null));
    }
}
