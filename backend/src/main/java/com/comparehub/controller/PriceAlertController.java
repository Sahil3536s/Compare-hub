package com.comparehub.controller;

import com.comparehub.dto.PriceAlertRequestDto;
import com.comparehub.dto.PriceAlertResponseDto;
import com.comparehub.security.UserPrincipal;
import com.comparehub.service.PriceAlertMonitoringService;
import com.comparehub.service.PriceAlertService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
public class PriceAlertController {

    private final PriceAlertService priceAlertService;

    private PriceAlertMonitoringService monitoringService;

    @Autowired(required = false)
    public void setMonitoringService(PriceAlertMonitoringService monitoringService) {
        this.monitoringService = monitoringService;
    }

    @PostMapping
    public ResponseEntity<PriceAlertResponseDto> createAlert(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @Valid @RequestBody PriceAlertRequestDto request) {
        request.setUserId(userPrincipal.getId());
        PriceAlertResponseDto created = priceAlertService.createPriceAlert(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public ResponseEntity<List<PriceAlertResponseDto>> getAlerts(
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        List<PriceAlertResponseDto> alerts = priceAlertService.getAlertsByUserId(userPrincipal.getId());
        return ResponseEntity.ok(alerts);
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<Map<String, Object>> toggleStatus(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @PathVariable("id") Long id,
            @RequestParam("active") boolean active) {
        priceAlertService.toggleAlertStatus(userPrincipal.getId(), id, active);
        return ResponseEntity.ok(Map.of("id", id, "active", active, "message", "Alert status updated"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteAlert(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @PathVariable("id") Long id) {
        priceAlertService.deleteAlert(userPrincipal.getId(), id);
        return ResponseEntity.ok(Map.of("message", "Alert deleted successfully"));
    }

    @GetMapping("/monitor-status")
    public ResponseEntity<?> getMonitorStatus() {
        if (monitoringService == null) {
            return ResponseEntity.ok(Map.of(
                    "monitoringEnabled", false,
                    "liveRetailerAvailable", false,
                    "configuredProviders", List.of(),
                    "emailDeliveryConfigured", false,
                    "blockerMessage", "Monitoring service unavailable."
            ));
        }
        return ResponseEntity.ok(monitoringService.getMonitorStatus());
    }

    @PostMapping("/check-now")
    public ResponseEntity<?> runCheckNow(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        if (userPrincipal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentication required."));
        }
        if (monitoringService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Monitoring service unavailable."));
        }
        return ResponseEntity.ok(monitoringService.evaluateAlertsForUser(userPrincipal.getId()));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'INTERNAL_OPS')")
    @PostMapping("/admin/check-now")
    public ResponseEntity<?> runGlobalCheckNow() {
        if (monitoringService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "Monitoring service unavailable."));
        }
        return ResponseEntity.ok(monitoringService.evaluateActiveAlerts());
    }

    @PatchMapping("/preferences")
    public ResponseEntity<Map<String, Object>> updatePreferences(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestParam(value = "emailAlertsConsent", required = false) Boolean emailAlertsConsent,
            @RequestParam(value = "pushAlertsConsent", required = false) Boolean pushAlertsConsent) {
        return ResponseEntity.ok(priceAlertService.updateUserNotificationPreferences(
                userPrincipal.getId(), emailAlertsConsent, pushAlertsConsent));
    }
}
