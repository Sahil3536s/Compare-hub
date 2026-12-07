package com.comparehub.model;

import lombok.Getter;

/**
 * Data provenance and source tiers for railway information.
 */
@Getter
public enum RailwayDataSourceType {
    DEMO("Curated demonstration dataset"),
    SCHEDULE_BENCHMARK("Standard Indian Railways timetable benchmark dataset"),
    LIVE_PARTNER_FEED("Live external railway partner API feed");

    private final String description;

    RailwayDataSourceType(String description) {
        this.description = description;
    }

    public boolean isLive() {
        return this == LIVE_PARTNER_FEED;
    }
}
