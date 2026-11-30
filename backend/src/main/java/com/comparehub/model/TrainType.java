package com.comparehub.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * Categories of passenger trains operated by Indian Railways.
 */
@Getter
public enum TrainType {
    VANDE_BHARAT("Vande Bharat Express"),
    RAJDHANI("Rajdhani Express"),
    SHATABDI("Shatabdi Express"),
    TEJAS("Tejas Express"),
    DURONTO("Duronto Express"),
    SUPERFAST("Superfast Express"),
    EXPRESS("Express"),
    SPECIAL("Special Express");

    private final String displayName;

    TrainType(String displayName) {
        this.displayName = displayName;
    }

    @JsonValue
    public String getDisplayName() {
        return displayName;
    }

    @JsonCreator
    public static TrainType fromString(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase().replace(" ", "_");
        for (TrainType type : values()) {
            if (type.name().equalsIgnoreCase(normalized) || type.displayName.equalsIgnoreCase(value.trim())) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown TrainType: " + value);
    }
}
