package com.parkflow.api.dto;

import com.parkflow.domain.ParkingExitResult;

public record VehicleExitResponse(long parkingDurationMin, long parkingFeeKrw) {
    public static VehicleExitResponse from(ParkingExitResult result) {
        return new VehicleExitResponse(result.parkingDurationMin(), result.parkingFeeKrw());
    }
}
