package com.parkflow.domain;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

public class ParkingRecord {
    private final long sessionId;
    private String plateNumber;
    private final Instant enter;
    private Instant out;
    private Long parkingFeeKrw;
    private ParkingSpace parkingSpace;

    public ParkingRecord(long sessionId,
        String plateNumber, 
        Clock entryClock,
        ParkingSpace parkingSpace
    ) {
        if(sessionId <= 0) {
            throw new IllegalArgumentException("Error: Invalid session id: " + sessionId);
        }

        if(plateNumber == null || plateNumber.isBlank()) {
            throw new IllegalArgumentException("Error: Invalid plate number: " + plateNumber);
        }

        if(entryClock == null) {
            throw new IllegalArgumentException("Error: Entry clock can't be null.");
        }

        if(parkingSpace == null) {
            throw new IllegalArgumentException("Error: Parking space can't be null.");
        }

        this.sessionId = sessionId;
        this.plateNumber = plateNumber;
        this.enter = Instant.now(entryClock);
        this.parkingSpace = parkingSpace;
    }

    public long getSessionId() {
        return sessionId;
    }

    public String getPlateNumber() {
        return plateNumber;
    }

    public Instant getEnter() {
        return enter;
    }

    public Instant getOut() {
        return out;
    }

    public Long getFee() {
        return parkingFeeKrw;
    }

    public void completeExit(Instant exitTime, long parkingFeeKrw) {
        if(this.out != null) {
            throw new IllegalStateException("Error: The vehicle has already exited");
        }

        if(exitTime == null) {
            throw new IllegalArgumentException(
                "Error: Exit time cannot be null."
            );
        }

        if(exitTime.isBefore(enter)) {
            throw new IllegalArgumentException("Error: exit time cannot be earlier than entry time");
        }

        if(parkingFeeKrw < 0) {
            throw new IllegalArgumentException("Error: Invalid fee: " + parkingFeeKrw);

        }

        this.out = exitTime;
        this.parkingFeeKrw = parkingFeeKrw;
    }

    ParkingSpace getParkingSpace() {
        return parkingSpace;
    }

    //static factory method only for persistence layer usage
    public static ParkingRecord restore(
        long sessionId,
        String plateNumber,
        Instant entryTime,
        Instant exitTime,
        Long parkingFeeKrw,
        ParkingSpace space
    ) {
        if(entryTime == null) {
            throw new IllegalArgumentException("Entry time cannot be null.");

        }
        if((exitTime == null) != (parkingFeeKrw == null)) {
            throw new IllegalArgumentException("Invalid complete session.");
        }
       
        ParkingRecord record = new ParkingRecord(
            sessionId, 
            plateNumber, 
            Clock.fixed(entryTime, ZoneOffset.UTC), 
            space
        );

        if(exitTime != null) {
            record.completeExit(exitTime, parkingFeeKrw);
        }
        return record;
    }
}
