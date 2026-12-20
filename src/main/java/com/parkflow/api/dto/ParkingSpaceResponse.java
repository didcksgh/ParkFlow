package com.parkflow.api.dto;

import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;

public record ParkingSpaceResponse(
    int spaceId,
    int floorNumber,
    int spaceNumber,
    ParkingSpaceState currentState
) {
    public static ParkingSpaceResponse from(ParkingSpaceSnapshot snapshot) {
        return new ParkingSpaceResponse(
            snapshot.spaceId(), 
            snapshot.floorNumber(), 
            snapshot.spaceNumber(), 
            snapshot.currentState()
        );
    }
}