package com.parkflow.domain;

public record ParkingEntryResult(
    long sessionId,
    int floorNumber,
    int spaceNumber
) {}
