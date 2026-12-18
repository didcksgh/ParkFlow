package com.parkflow.api.dto;

import com.parkflow.domain.SpaceSummary;

public record SpaceSummaryResponse(
    int totalSpaceCount, 
    int occupiedSpaceCount, 
    int availableSpaceCount
) {
    public static SpaceSummaryResponse from(SpaceSummary summary) {
        return new SpaceSummaryResponse(
            summary.totalSpaceCount(), 
            summary.occupiedSpaceCount(), 
            summary.availableSpaceCount()
        );
    }
}