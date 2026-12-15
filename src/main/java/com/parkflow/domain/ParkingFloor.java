package com.parkflow.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class ParkingFloor {
    private final int floorNumber;
    private final Map<Integer, ParkingSpace> spaces;

    public ParkingFloor(int floorNumber, List<ParkingSpace>  spaces) {
        if(floorNumber <= 0) {
            throw new IllegalArgumentException("Floor number should be positive.");
        }
        if(spaces == null) {
            throw new IllegalArgumentException("List of parking space can't be null.");

        }
        this.floorNumber = floorNumber;
        this.spaces = new TreeMap<>();
        for(ParkingSpace ps : spaces) {
            if(ps == null) {
                throw new IllegalArgumentException("Parking space cannot be null.");

            }
            if(this.spaces.containsKey(ps.getSpaceNumber())) { 
                throw new IllegalArgumentException("Space number cannot be duplicated.");
            }
            if(ps.getFloorNumber() != this.floorNumber) { 
                throw new IllegalArgumentException("Parking space is not in the floor number.");
            }

            this.spaces.put(ps.getSpaceNumber(), ps);
        }
    }

    public int getFloorNumber() {
        return floorNumber;
    }

    private int getTotalSpace() {
        return spaces.size();
    }

    private int getAvailableSpace() {
        int availableSpaceCount = 0;
        for(ParkingSpace ps : spaces.values()) {
            if(ps.isAvailable()) {
                availableSpaceCount++;
            }
        }
        return availableSpaceCount;
    }

    public SpaceSummary getSpaceSummary() {
        int totalSpaceCount = getTotalSpace();
        int availableSpaceCount = getAvailableSpace();

        return new SpaceSummary(totalSpaceCount, totalSpaceCount - availableSpaceCount, availableSpaceCount);
    }

    List<ParkingSpace> getSpaces() {
        return List.copyOf(spaces.values());
    }

    List<ParkingSpaceSnapShot> getSpaceSnapShots() {
        List<ParkingSpaceSnapShot> list = new ArrayList<>();
        for(int spaceNumber = 0; spaceNumber < spaces.size(); spaceNumber++) {
            list.add(spaces.get(spaceNumber).toSnapShot());
        }
        return list;
    }
}