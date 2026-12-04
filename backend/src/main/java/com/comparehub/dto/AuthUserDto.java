package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthUserDto {
    private Long id;
    private String name;
    private String email;
    private Boolean emailVerified;
    private Instant emailVerifiedAt;
    private Boolean emailAlertsConsent;
    private Boolean pushAlertsConsent;

    public AuthUserDto(Long id, String name, String email) {
        this.id = id;
        this.name = name;
        this.email = email;
    }
}
