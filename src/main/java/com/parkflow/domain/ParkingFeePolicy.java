package com.parkflow.domain;

import java.time.Duration;
import java.time.Instant;

public final class ParkingFeePolicy {
    private final static int GRACE_PERIOD = 30;
    private final static int FARE = 1000;
    private final static int MINUTES = 10;

    private ParkingFeePolicy() {}

    public static long calculateFee(Instant entryTime, Instant exitTime) {
        if(entryTime == null || exitTime == null) {
            throw new IllegalArgumentException("Time can't be null.");
        }

        if(exitTime.isBefore(entryTime)) {
            throw new IllegalArgumentException("Exit time must not be before entry time.");
        }
        long min = Duration.between(entryTime, exitTime).toMinutes();

        min -= GRACE_PERIOD;

        if(min <= 0) {
            return 0;
        }
        long remain = min % MINUTES;
        long quo = min / MINUTES;

        if(remain != 0) {
            quo++;
        }

        return FARE * quo;
    }
    
}
