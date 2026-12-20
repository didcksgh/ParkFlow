package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ParkingFloorTest {

    @Test
    void parkingFloorConstructor_generateValidParkingFloor() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }
        ParkingFloor floor = new ParkingFloor(1, list);

        assertEquals(1, floor.getFloorNumber());
        for(int i = 0; i < list.size(); i++) {
            assertEquals(list.get(i), floor.getSpaces().get(i));
        }
    }

    @Test
    void parkingFloorConstructor_acceptEmptyList() {
        ParkingFloor pf = new ParkingFloor(1, new ArrayList<>());

        assertEquals(1, pf.getFloorNumber());
        assertTrue(pf.getSpaces().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void parkingFloorConstructor_whenFloorNumberInvalid(int floorNumber) {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingFloor(floorNumber, new ArrayList<>())
        );
    }
    
    @Test
    void parkingFloorConstructor_whenListIsNull() {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingFloor(1, null)
        );
    }

    @Test
    void parkingFloorConstructor_whenParkingSpaceIsNullInTheList() {
        List<ParkingSpace> list = new ArrayList<>();
        list.add(null);

        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingFloor(1, list)
        );
    }

    @Test
    void parkingFloorConstructor_whenDuplicatedSpaceNumber() {
        List<ParkingSpace> list = new ArrayList<>();
        list.add(new ParkingSpace(1, 1, 1));
        list.add(new ParkingSpace(2, 1, 1));

        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingFloor(1, list)
        );
    }

    @Test
    void parkingFloorConstructor_whenFloorIsNotSame() {
        List<ParkingSpace> list = new ArrayList<>();
        list.add(new ParkingSpace(1, 1, 1));
        list.add(new ParkingSpace(2, 2, 2));

        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingFloor(1, list)
        );
    }

    @Test
    void getSpaceSummary_whenEverySpaceIsAvailable() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }
        ParkingFloor floor = new ParkingFloor(1, list);
        SpaceSummary summary = floor.getSpaceSummary();

        assertEquals(3, summary.totalSpaceCount());
        assertEquals(3, summary.availableSpaceCount());
        assertEquals(0, summary.occupiedSpaceCount());
    }

    @Test
    void getSpaceSummary_whenEverySpaceIsOccupied() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
            list.getLast().allocate();
        }
        ParkingFloor floor = new ParkingFloor(1, list);
        SpaceSummary summary = floor.getSpaceSummary();

        assertEquals(3, summary.totalSpaceCount());
        assertEquals(0, summary.availableSpaceCount());
        assertEquals(3, summary.occupiedSpaceCount());
    }

    @Test
    void getSpaceSummary_whenSomeSpaceIsOccupied() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }

        list.getLast().allocate();
        ParkingFloor floor = new ParkingFloor(1, list);
        SpaceSummary summary = floor.getSpaceSummary();

        assertEquals(3, summary.totalSpaceCount());
        assertEquals(2, summary.availableSpaceCount());
        assertEquals(1, summary.occupiedSpaceCount());
    }

    @Test
    void getSpaceSummary_emptyFloor() {
        ParkingFloor floor = new ParkingFloor(1, new ArrayList<>());
        SpaceSummary summary = floor.getSpaceSummary();

        assertEquals(0, summary.totalSpaceCount());
        assertEquals(0, summary.availableSpaceCount());
        assertEquals(0, summary.occupiedSpaceCount());
    }

    @Test
    void getSpaceSummary_SpaceAllAvailable_afterOneVehicleParked() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }
        ParkingFloor floor = new ParkingFloor(1, list);
        SpaceSummary summary = floor.getSpaceSummary();

        assertEquals(3, summary.totalSpaceCount());
        assertEquals(3, summary.availableSpaceCount());
        assertEquals(0, summary.occupiedSpaceCount());

        list.getFirst().allocate();
        SpaceSummary updatedSummary = floor.getSpaceSummary();

        assertEquals(2, updatedSummary.availableSpaceCount());
        assertEquals(1, updatedSummary.occupiedSpaceCount());

        list.getFirst().release();
        SpaceSummary lastSummary = floor.getSpaceSummary();

        assertEquals(3, lastSummary.availableSpaceCount());
        assertEquals(0, lastSummary.occupiedSpaceCount());
    }

    @Test
    void getSpaces_whenNotOrderedList_returnsAscendingOrder() {
        List<ParkingSpace> list = new ArrayList<>();

        list.add(new ParkingSpace(1, 1, 3));
        list.add(new ParkingSpace(2, 1, 2));
        list.add(new ParkingSpace(3, 1, 5));

        ParkingFloor floor = new ParkingFloor(1, list);
        List<ParkingSpace> spaces = floor.getSpaces();

        assertEquals(2, spaces.get(0).getSpaceNumber());
        assertEquals(3, spaces.get(1).getSpaceNumber());
        assertEquals(5, spaces.get(2).getSpaceNumber());
    }

    @Test
    void getSpaces_whenListIsChanged_floorRemainsUnChanged() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }
        ParkingFloor floor = new ParkingFloor(1, list);

        list.add(new ParkingSpace(4, 1, 4));
        List<ParkingSpace> spaces = floor.getSpaces();

        assertTrue(spaces.size() == 3);
        assertEquals(3, spaces.getLast().getSpaceId());
        assertEquals(3, spaces.getLast().getSpaceNumber());
    }

    @Test
    void getSpaces_RequestDeniedWhenStructureOfReturnedListModified() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }
        ParkingFloor floor = new ParkingFloor(1, list);

        List<ParkingSpace> spaces = floor.getSpaces();
        
        assertThrows(
            UnsupportedOperationException.class, 
            () -> spaces.remove(spaces.size() - 1)
        );

        assertEquals(3, floor.getSpaceSummary().totalSpaceCount());
    }

    @Test
    void getSpaces_shareObjectReference() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }

        ParkingFloor floor = new ParkingFloor(1, list);

        List<ParkingSpace> spaces = floor.getSpaces();

       assertSame(list.getFirst(), spaces.getFirst());
    }

    @Test
    void getSpaceSnapshots_returnsCorrectValuesInAscendingOrder() {
        List<ParkingSpace> list = new ArrayList<>();

        list.add(new ParkingSpace(1, 1, 3));
        list.add(new ParkingSpace(2, 1, 2));
        list.add(new ParkingSpace(3, 1, 5));

        list.get(1).allocate();
        ParkingFloor floor = new ParkingFloor(1, list);

        List<ParkingSpaceSnapshot> snapshots = floor.getSpaceSnapshots();

        assertEquals(3, snapshots.size());

        assertEquals(2, snapshots.get(0).spaceId());
        assertEquals(1, snapshots.get(0).floorNumber());
        assertEquals(2, snapshots.get(0).spaceNumber());
        assertEquals(ParkingSpaceState.OCCUPIED, snapshots.get(0).currentState());

        assertEquals(1, snapshots.get(1).spaceId());
        assertEquals(1, snapshots.get(1).floorNumber());
        assertEquals(3, snapshots.get(1).spaceNumber());
        assertEquals(ParkingSpaceState.AVAILABLE, snapshots.get(1).currentState());

        assertEquals(3, snapshots.get(2).spaceId());
        assertEquals(1, snapshots.get(2).floorNumber());
        assertEquals(5, snapshots.get(2).spaceNumber());
        assertEquals(ParkingSpaceState.AVAILABLE, snapshots.get(2).currentState());
    }

    @Test
    void getSpaceSnapshots_preserveStateAfterOriginalChanges() {
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }

        ParkingFloor floor = new ParkingFloor(1, list);

        List<ParkingSpaceSnapshot> beforeSnapshots = floor.getSpaceSnapshots();
        
        list.get(0).allocate();

        List<ParkingSpaceSnapshot> afterSnapshots = floor.getSpaceSnapshots();

        assertEquals(3, beforeSnapshots.size());
        assertEquals(3, afterSnapshots.size());

        assertEquals(
            new ParkingSpaceSnapshot(1, 1, 1, ParkingSpaceState.AVAILABLE),
            beforeSnapshots.get(0)
        );

        assertEquals(
            new ParkingSpaceSnapshot(2, 1, 2, ParkingSpaceState.AVAILABLE),
            beforeSnapshots.get(1)
        );

        assertEquals(
            new ParkingSpaceSnapshot(3, 1, 3, ParkingSpaceState.AVAILABLE),
            beforeSnapshots.get(2)
        );

        assertEquals(
            new ParkingSpaceSnapshot(1, 1, 1, ParkingSpaceState.OCCUPIED),
            afterSnapshots.get(0)
        );

        assertEquals(
            new ParkingSpaceSnapshot(2, 1, 2, ParkingSpaceState.AVAILABLE),
            afterSnapshots.get(1)
        );

        assertEquals(
            new ParkingSpaceSnapshot(3, 1, 3, ParkingSpaceState.AVAILABLE),
            afterSnapshots.get(2)
        );
    }

    @Test
    void getSpaceSnapshots_whenReturnedListModified_throwsException(){
        List<ParkingSpace> list = new ArrayList<>();

        for(int i = 0; i < 3; i++) {
            list.add(new ParkingSpace(i + 1, 1, i + 1));
        }

        ParkingFloor floor = new ParkingFloor(1, list);

        List<ParkingSpaceSnapshot> snapshots = floor.getSpaceSnapshots();

        assertThrows(
            UnsupportedOperationException.class, 
            () -> snapshots.remove(0)
        );

        assertEquals(3, snapshots.size());
        assertEquals(3, floor.getSpaceSummary().totalSpaceCount());
    }

    @Test
    void getSpaceSnapshots_whenFloorIsEmpty_returnsEmptyList() {
        ParkingFloor floor = new ParkingFloor(1, new ArrayList<>());

        List<ParkingSpaceSnapshot> snapshots = floor.getSpaceSnapshots();

        assertNotNull(snapshots);
        assertEquals(List.of(), snapshots);
    }
}