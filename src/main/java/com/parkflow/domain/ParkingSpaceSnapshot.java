package com.parkflow.domain;

public record ParkingSpaceSnapshot(
    int spaceId, 
    int floorNumber, 
    int spaceNumber, 
    ParkingSpaceState currentState
) {}
