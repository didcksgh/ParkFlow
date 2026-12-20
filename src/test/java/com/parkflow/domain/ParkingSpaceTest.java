package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ParkingSpaceTest {

    @Test
    void parkingSpaceConstructor_validParameters() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertEquals(1, space.getSpaceId());
        assertEquals(2, space.getFloorNumber());
        assertEquals(3, space.getSpaceNumber());
        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void parkingSpaceConstructor_invalidSpaceId_throwsException(int spaceId) {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingSpace(spaceId, 1, 1)
        );
    }

    @ParameterizedTest
    @ValueSource(ints = {-2, 0})
    void parkingSpaceConstructor_invalidFloorNumber_throwsException(int floorNumber) {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingSpace(1, floorNumber, 1)
        );
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void parkingSpaceConstructor_invalidSpaceNumber_throwsException(int spaceNumber) {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingSpace(1, 1, spaceNumber)
        );
    }

    @Test
    void allocate_whenSpaceAlreadyOccupied() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        space.allocate();

        assertEquals(ParkingSpaceState.OCCUPIED, space.getCurrentState());

        assertThrows(
            IllegalStateException.class, 
            () -> space.allocate()
        );

        assertEquals(ParkingSpaceState.OCCUPIED, space.getCurrentState());
    }

    @Test
    void release_whenSpaceAlreadyReleased() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        space.allocate();

        assertEquals(ParkingSpaceState.OCCUPIED, space.getCurrentState());

        space.release();

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        assertThrows(
            IllegalStateException.class, 
            () -> space.release()
        );

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());
    }
    
    @Test
    void isAvailable_whenInitialized() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertTrue(space.isAvailable());
    }

    @Test
    void isAvailable_whenRelease() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        space.allocate();

        assertEquals(ParkingSpaceState.OCCUPIED, space.getCurrentState());

        space.release();

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        assertTrue(space.isAvailable());

    }

    @Test
    void isAvailable_whenAllocate() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        space.allocate();
        assertFalse(space.isAvailable());
    }

    @Test
    void spaceCycle_validCycle() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        space.allocate();

        assertEquals(ParkingSpaceState.OCCUPIED, space.getCurrentState());

        space.release();

        assertEquals(ParkingSpaceState.AVAILABLE, space.getCurrentState());

        space.allocate();

        assertEquals(ParkingSpaceState.OCCUPIED, space.getCurrentState());
    }
    
    @Test
    void toSnapshot_returnsCorrectValues() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        space.allocate();

        ParkingSpaceSnapshot snapshot = space.toSnapshot();

        assertEquals(1, snapshot.spaceId());
        assertEquals(2, snapshot.floorNumber());
        assertEquals(3, snapshot.spaceNumber());
        assertEquals(ParkingSpaceState.OCCUPIED, snapshot.currentState());
    }

    @Test
    void toSnapshot_preserveStateAfterOriginalChanges() {
        ParkingSpace space = new ParkingSpace(1, 2, 3);

        ParkingSpaceSnapshot beforeSnapshot = space.toSnapshot();

        space.allocate();

        ParkingSpaceSnapshot afterSnapshot = space.toSnapshot();

        assertEquals(1, beforeSnapshot.spaceId());
        assertEquals(2, beforeSnapshot.floorNumber());
        assertEquals(3, beforeSnapshot.spaceNumber());
        assertEquals(ParkingSpaceState.AVAILABLE, beforeSnapshot.currentState());
        
        assertEquals(1, afterSnapshot.spaceId());
        assertEquals(2, afterSnapshot.floorNumber());
        assertEquals(3, afterSnapshot.spaceNumber());
        assertEquals(ParkingSpaceState.OCCUPIED, afterSnapshot.currentState());
    }
}