package com.parkflow.domain;

public record ParkingEntryResult(
    long sessionId,
    int floorNumberl,
    int spaceNumber
) {}
