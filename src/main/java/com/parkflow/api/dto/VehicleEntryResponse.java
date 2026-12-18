package com.parkflow.api.dto;

import com.parkflow.domain.ParkingEntryResult;

public record VehicleEntryResponse(int lotId, long sessionId, int floorNumber, int spaceNumber) {
    public static VehicleEntryResponse from(
        int lotId,
        ParkingEntryResult result
    ) {
        return new VehicleEntryResponse(
            lotId, 
            result.sessionId(), 
            result.floorNumber(), 
            result.spaceNumber()
        );
    }
}