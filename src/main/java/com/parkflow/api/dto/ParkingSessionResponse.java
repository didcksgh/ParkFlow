package com.parkflow.api.dto;

import java.time.Instant;

import com.parkflow.domain.ParkingSessionSnapshot;

public record ParkingSessionResponse(
    long sessionId,
    String plateNumber, 
    Instant entryTime, 
    Instant exitTime, 
    Long parkingFeeKrw,
    int floorNumber,
    int spaceNumber
) {
    public static ParkingSessionResponse from(ParkingSessionSnapshot snapshot) {
        return new ParkingSessionResponse(
            snapshot.sessionId(), 
            snapshot.plateNumber(), 
            snapshot.entryTime(), 
            snapshot.exitTime(), 
            snapshot.parkingFeeKrw(), 
            snapshot.floorNumber(), 
            snapshot.spaceNumber()
        );
    }
}
