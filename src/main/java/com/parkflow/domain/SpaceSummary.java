package com.parkflow.domain;

public record SpaceSummary(
    int totalSpaceCount,
    int occupiedSpaceCount,
    int availableSpaceCount
) {}

