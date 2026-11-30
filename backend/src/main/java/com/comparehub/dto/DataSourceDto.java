package com.comparehub.dto;

import com.comparehub.model.RailwayDataSourceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Data provenance and transparency disclosure metadata.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataSourceDto {
    private RailwayDataSourceType sourceType;
    private String providerName;
    private Instant retrievedAt;
    private boolean isLiveData;
    private String freshnessInfo;
    private String disclaimer;
}
