package com.parkflow.domain;
import java.time.Clock;
import java.time.Instant;

public class ParkingRecord {
    private Instant enter;
    private Instant out;

    public ParkingRecord(Clock enter) {
        this.enter = Instant.now(enter);
    }

    public Instant getEnter() {
        return enter;
    }

    public Instant getOut() {
        return out;
    }

    public void setOut(Clock out) {
        Instant exitTime = Instant.now(out);
        if(exitTime.isBefore(enter)) {
            throw new IllegalArgumentException("Error: exit time cannot be eariler than entry time");
        }
        this.out = exitTime;

    }
}
