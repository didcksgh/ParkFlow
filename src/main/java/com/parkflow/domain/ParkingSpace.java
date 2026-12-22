package com.parkflow.domain;

public class ParkingSpace {
    private final int spaceId;
    private final int floorNumber;
    private final int spaceNumber;
    private ParkingSpaceState currentState;

    public ParkingSpace(int spaceId, int floorNumber, int spaceNumber) {
        if(floorNumber <= 0) {
            throw new IllegalArgumentException("The floor number should be positive.");
        }
        if(spaceNumber <= 0) {
            throw new IllegalArgumentException("The space number should be positive.");

        }
        if(spaceId <= 0) {
            throw new IllegalArgumentException("The space ID should be positive.");
        }
        this.spaceId = spaceId;
        this.floorNumber = floorNumber;
        this.spaceNumber = spaceNumber;
        this.currentState = ParkingSpaceState.AVAILABLE;
    }

    public int getSpaceId() {
        return spaceId;
    }
    
    public int getFloorNumber() {
        return floorNumber;
    }

    public int getSpaceNumber() {
        return spaceNumber;
    }

    public ParkingSpaceState getCurrentState() {
        return currentState;
    }

    public boolean isAvailable() {
        return currentState == ParkingSpaceState.AVAILABLE;
    }

    void allocate() {
        if(currentState == ParkingSpaceState.OCCUPIED) {
            throw new IllegalStateException("Parking space is already occupied");
        }
        currentState = ParkingSpaceState.OCCUPIED;
    }

    void release() {
        if(currentState == ParkingSpaceState.AVAILABLE) {
            throw new IllegalStateException("Parking space is already empty");
        }
        currentState = ParkingSpaceState.AVAILABLE;
    }

    ParkingSpaceSnapshot toSnapshot() {
        return new ParkingSpaceSnapshot(spaceId, floorNumber, spaceNumber, currentState);
    }

    //Only for Persistence layer usage
    public static ParkingSpace restore(
        int spaceId,
        int floorNumber,
        int spaceNumber,
        boolean isOccupied
    ) {
        ParkingSpace space = new ParkingSpace(spaceId, floorNumber, spaceNumber);

        if(isOccupied) space.allocate();

        return space;
    }
}