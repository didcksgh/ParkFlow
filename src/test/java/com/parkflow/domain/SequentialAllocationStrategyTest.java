package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class SequentialAllocationStrategyTest {
    private final AllocationStrategy allocationStrategy = 
        new SequentialAllocationStrategy();

    private List<ParkingFloor> createFloors(List<Integer> floorCapacities) {
        List<ParkingFloor> floors = new ArrayList<>();
        int spaceId = 1;
        for(int floorNumber = 0; floorNumber < floorCapacities.size(); floorNumber++) {
            List<ParkingSpace> spaces = new ArrayList<>();

            for(int i = 0; i < floorCapacities.get(floorNumber); i++) {
                spaces.add(new ParkingSpace(spaceId++, floorNumber + 1, i + 1));
            }
            ParkingFloor floor = new ParkingFloor(floorNumber + 1, spaces);
            floors.add(floor);
        }
        return floors;
    }

    @Test
    void findAvailableSpace_whenAllSpacesAvailable_returnsFirstSpace() {
        List<ParkingFloor> floors = createFloors(List.of(3, 3, 3));

        Optional<ParkingSpace> selectedSpace = allocationStrategy.findAvailableSpace(floors);
        
        assertTrue(selectedSpace.isPresent());

        ParkingSpace space = selectedSpace.get();
        assertEquals(1,space.getFloorNumber());
        assertEquals(1, space.getSpaceId());
        assertEquals(1, space.getSpaceNumber());
        assertSame(floors.get(0).getSpaces().get(0), space);

        for(ParkingFloor floor : floors) {
            for(ParkingSpace s : floor.getSpaces()) {
                assertTrue(s.isAvailable());
            }
        }
    }  

    @Test
    void findAvailableSpace_whenFirstSpaceOccupied_returnsNextSpace() {
        List<ParkingFloor> floors = createFloors(List.of(3, 3));

        Optional<ParkingSpace> beforeSelectedSpace = allocationStrategy.findAvailableSpace(floors);
        
        assertTrue(beforeSelectedSpace.isPresent());

        ParkingSpace beforeSpace = beforeSelectedSpace.get();

        beforeSpace.allocate();

        Optional<ParkingSpace> afterSelectedSpace = allocationStrategy.findAvailableSpace(floors);

        assertTrue(afterSelectedSpace.isPresent());

        ParkingSpace afterSpace = afterSelectedSpace.get();

        assertEquals(
            floors.get(0).getSpaces().get(1),
            afterSpace
        );

        assertEquals(
            floors.get(0).getSpaces().get(0),
            beforeSpace
        );

        assertEquals(
            ParkingSpaceState.OCCUPIED, 
            beforeSpace.getCurrentState()
        );

        assertEquals(
            ParkingSpaceState.AVAILABLE, 
            afterSpace.getCurrentState()
        );
    }

    @Test
    void findAvailableSpace_whenFirstFloorFull_returnsNextFloorSpace() {
        List<ParkingFloor> floors = createFloors(List.of(3, 3));

        for(int i = 0; i < 3; i++) {
            Optional<ParkingSpace> selectedSpace = allocationStrategy.findAvailableSpace(floors);
            assertTrue(selectedSpace.isPresent());

            ParkingSpace space = selectedSpace.get();
            assertEquals(1, space.getFloorNumber());
            space.allocate();
        }

        Optional<ParkingSpace> selectedSpace2 = allocationStrategy.findAvailableSpace(floors);
        assertTrue(selectedSpace2.isPresent());

        ParkingSpace space2 = selectedSpace2.get();
        
        assertSame(
            floors.get(1).getSpaces().get(0), 
            space2
        );

        assertEquals(
            ParkingSpaceState.AVAILABLE, 
            space2.getCurrentState()
        );
    }

    @Test
    void findAvailableSpace_whenAllSpacesOccupied_returnsEmpty() {
        List<ParkingFloor> floors = createFloors(List.of(3, 3));

        for(ParkingFloor floor : floors) {
            for(ParkingSpace space : floor.getSpaces()) {
                space.allocate();
            }
        }

        Optional<ParkingSpace> selectedSpace = allocationStrategy.findAvailableSpace(floors);
        assertTrue(selectedSpace.isEmpty());

        for(ParkingFloor floor : floors) {
            for(ParkingSpace space : floor.getSpaces()) {
                assertFalse(space.isAvailable());
            }
        }
    }

    @Test
    void findAvailableSpace_whenNoFloors_returnsEmpty() {
        List<ParkingFloor> floors = createFloors(List.of());

        Optional<ParkingSpace> selectedSpace = allocationStrategy.findAvailableSpace(floors);
        assertTrue(selectedSpace.isEmpty());
        assertEquals(0, floors.size());
    }

    @Test
    void findAvailableSpace_whenFirstFloorEmpty_returnsNextFloorSpace() {
        List<ParkingFloor> floors = createFloors(List.of(0, 3));

        Optional<ParkingSpace> selectedSpace = allocationStrategy.findAvailableSpace(floors);
        assertTrue(selectedSpace.isPresent());

        ParkingSpace space = selectedSpace.get();
        
        assertSame(
            floors.get(1).getSpaces().get(0), 
            space
        );

        assertEquals(
            ParkingSpaceState.AVAILABLE, 
            space.getCurrentState()
        );
    }
}