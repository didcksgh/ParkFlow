package com.parkflow.api.dto;

import java.time.Instant;

public record ParkingSessionResponse(
    long sessionId,
    String plateNumber, 
    Instant entryTime, 
    Instant exitTime, 
    Long parkingFeeKrw) {}
