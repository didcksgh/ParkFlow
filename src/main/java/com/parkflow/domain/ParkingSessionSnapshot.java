package com.parkflow.domain;

import java.time.Instant;

/**
 * Immutable read-only representation of a parking session.
 * Pregvents callers from directly accessing and modifying
 * 
 * ParkingSessionSnapshot
 * @param sessionId
 * @param plateNumber
 * @param entryTime
 * @param exitTime
 * @param parkingFeeKrw
 * @param floorNumber
 * @param spaceNumber
 */
public record ParkingSessionSnapshot(
    long sessionId,
    String plateNumber,
    Instant entryTime,
    Instant exitTime,
    Long parkingFeeKrw,
    int floorNumber,
    int spaceNumber
) {}