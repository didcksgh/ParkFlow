package com.parkflow.domain;

import java.util.List;
import java.util.Optional;

/**
 * Select the first available parking space based on ascending floor number and space number
 * 
 * Preconditions:
 * - The floor list must be non-null and sorted by floor number
 * - All floor elements must be non=null
 * - Spaces within each floor must be sorted by space number
 * 
 * This strategy dose not modify parking space states.
 * SequentialAllocationStrategy
 */
public class SequentialAllocationStrategy implements AllocationStrategy{
    
    @Override
    public Optional<ParkingSpace> findAvailableSpace(List<ParkingFloor> floors) {
        for(ParkingFloor floor : floors) {
            //search the parking space
            for(ParkingSpace space : floor.getSpaces()) {
                if(space.isAvailable()) {
                    return Optional.of(space);
                }
            }
        }
        return Optional.empty();
    }
}
