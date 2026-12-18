package com.parkflow.api.dto;

import com.parkflow.domain.FloorSummary;

public record FloorSummaryResponse(int floorNumber, SpaceSummaryResponse spaceSummary) {
    public static FloorSummaryResponse from(FloorSummary summary) {
        return new FloorSummaryResponse(
            summary.floorNumber(), 
            SpaceSummaryResponse.from(summary.spaceSummary())
        );
    }
}