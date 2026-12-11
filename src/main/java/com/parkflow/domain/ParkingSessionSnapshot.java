package com.parkflow.domain;

import java.time.Instant;

//To avoid calling parking record when the record is called only for read
//can avoid to modify the record
public record ParkingSessionSnapshot(long sessionId,
    String plateNumber,
    Instant entryTime,
    Instant exitTime,
    Long parkingFeeKrw) {}