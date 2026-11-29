package com.comparehub.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * Supported Indian Railways travel classes.
 */
@Getter
public enum RailwayClass {
    FIRST_AC("1A", "AC First Class"),
    SECOND_AC("2A", "AC 2 Tier"),
    THIRD_AC("3A", "AC 3 Tier"),
    THIRD_AC_ECONOMY("3E", "AC 3 Economy"),
    SLEEPER("SL", "Sleeper Class"),
    AC_CHAIR_CAR("CC", "AC Chair Car"),
    EXECUTIVE_CHAIR_CAR("EC", "Executive Chair Car"),
    SECOND_SITTING("2S", "Second Sitting");

    private final String code;
    private final String displayName;

    RailwayClass(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    @JsonValue
    public String getCode() {
        return code;
    }

    @JsonCreator
    public static RailwayClass fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (RailwayClass rc : values()) {
            if (rc.code.equalsIgnoreCase(normalized) || rc.name().equalsIgnoreCase(normalized)) {
                return rc;
            }
        }
        throw new IllegalArgumentException("Unknown RailwayClass code or name: " + code);
    }
}
