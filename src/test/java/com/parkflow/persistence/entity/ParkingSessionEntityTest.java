package com.parkflow.persistence.entity;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ParkingSessionEntityTest {
    private static final int LOT_ID = 1;
    private static final long SESSION_ID = 130L;
    private static final String ORIGINAL_PLATE = "123가4567";
    private static final String NEW_PLATE = "123나4567";
    private static final Instant ENTRY_TIME = Instant.parse("2026-11-05T10:00:00Z");
    private static final Instant EXIT_TIME = Instant.parse("2026-11-05T11:35:00Z");
    private static final long PARKING_FEE = 7000L;

    private ParkingLotEntity lot;
    private ParkingFloorEntity floor;
    private ParkingSpaceEntity originalSpace;
    private ParkingSessionEntity session;

    @BeforeEach
    void setUp() {
        lot = new ParkingLotEntity(LOT_ID);
        floor = new ParkingFloorEntity(lot, 1);
        originalSpace = new ParkingSpaceEntity(floor, 1, 1);
        session = new ParkingSessionEntity(
            originalSpace, SESSION_ID, ORIGINAL_PLATE, ENTRY_TIME
        );
    }

    private void assertSessionIdentityUnchanged() {
        assertEquals(LOT_ID, session.getId().getLotId());
        assertEquals(SESSION_ID, session.getId().getSessionId());
        assertEquals(ENTRY_TIME, session.getEntryTime());
    }

    private void assertSpace(ParkingSpaceEntity expected) {
        assertEquals(expected.getId().getSpaceId(), session.getSpaceId());
        assertSame(expected, session.getParkingSpace());
    }

    private void assertActiveSession() {
        assertTrue(session.isActive());
        assertNull(session.getExitTime());
        assertNull(session.getParkingFeeKrw());
    }

    private void assertCompletedSession() {
        assertFalse(session.isActive());
        assertEquals(EXIT_TIME, session.getExitTime());
        assertEquals(Math.toIntExact(PARKING_FEE), session.getParkingFeeKrw());
    }

    // Initial state and exit

    @Test
    void constructor_createsActiveSessionWithExpectedIdentityAndSpace() {
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertSpace(originalSpace);
        assertActiveSession();
    }

    @Test
    void applyExit_marksSessionAsCompletedAndPreservesIdentityAndSpace() {
        session.applyExit(EXIT_TIME, PARKING_FEE);

        assertCompletedSession();
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertSpace(originalSpace);
    }

    // License plate correction

    @ParameterizedTest
    @ValueSource(strings = {"12나3456", NEW_PLATE})
    void updatePlateNumber_whenActive_updatesOnlyPlateNumber(String newPlate) {
        session.updatePlateNumber(newPlate);

        assertEquals(newPlate, session.getPlateNumber());
        assertSessionIdentityUnchanged();
        assertSpace(originalSpace);
        assertActiveSession();
    }

    @Test
    void updatePlateNumber_whenCompleted_preservesExitTimeAndFee() {
        session.applyExit(EXIT_TIME, PARKING_FEE);

        session.updatePlateNumber(NEW_PLATE);

        assertEquals(NEW_PLATE, session.getPlateNumber());
        assertSessionIdentityUnchanged();
        assertSpace(originalSpace);
        assertCompletedSession();
    }

    @Test
    void updatePlateNumber_whenUnchanged_preservesActiveSession() {
        session.updatePlateNumber(ORIGINAL_PLATE);

        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertSessionIdentityUnchanged();
        assertSpace(originalSpace);
        assertActiveSession();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        " ", "ABC123", "1가4567", "1234가4567", "123A4567", "123가456"
    })
    void updatePlateNumber_whenInvalid_rejectsWithoutChangingActiveSession(
        String invalidPlate
    ) {
        assertThrows(IllegalArgumentException.class,
            () -> session.updatePlateNumber(invalidPlate));

        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertSessionIdentityUnchanged();
        assertSpace(originalSpace);
        assertActiveSession();
    }

    @Test
    void updatePlateNumber_whenInvalidAndCompleted_preservesCompletedSession() {
        session.applyExit(EXIT_TIME, PARKING_FEE);

        assertThrows(IllegalArgumentException.class,
            () -> session.updatePlateNumber("ABC123"));

        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertSessionIdentityUnchanged();
        assertSpace(originalSpace);
        assertCompletedSession();
    }

    // Parking space reallocation

    @Test
    void reassignParkingSpace_whenSameFloor_updatesScalarIdAndAssociation() {
        ParkingSpaceEntity newSpace = new ParkingSpaceEntity(floor, 2, 2);

        session.reassignParkingSpace(newSpace);

        assertSpace(newSpace);
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertActiveSession();
    }

    @Test
    void reassignParkingSpace_whenDifferentFloorInSameLot_updatesBothFields() {
        ParkingFloorEntity secondFloor = new ParkingFloorEntity(lot, 2);
        ParkingSpaceEntity newSpace = new ParkingSpaceEntity(secondFloor, 16, 1);

        session.reassignParkingSpace(newSpace);

        assertSpace(newSpace);
        assertEquals(2, session.getParkingSpace().getFloorNumber());
        assertEquals(1, session.getParkingSpace().getSpaceNumber());
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertActiveSession();
    }

    @Test
    void reassignParkingSpace_whenNull_rejectsWithoutChangingSession() {
        assertThrows(IllegalArgumentException.class,
            () -> session.reassignParkingSpace(null));

        assertSpace(originalSpace);
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertActiveSession();
    }

    @Test
    void reassignParkingSpace_whenDifferentLot_rejectsWithoutChangingSession() {
        ParkingLotEntity otherLot = new ParkingLotEntity(2);
        ParkingFloorEntity otherFloor = new ParkingFloorEntity(otherLot, 1);
        ParkingSpaceEntity otherSpace = new ParkingSpaceEntity(otherFloor, 2, 2);

        assertThrows(IllegalArgumentException.class,
            () -> session.reassignParkingSpace(otherSpace));

        assertSpace(originalSpace);
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertActiveSession();
    }

    @Test
    void reassignParkingSpace_whenSameSpaceId_rejectsEvenForDifferentObject() {
        ParkingSpaceEntity sameSpace = new ParkingSpaceEntity(floor, 1, 1);
        assertNotSame(originalSpace, sameSpace);

        assertThrows(IllegalArgumentException.class,
            () -> session.reassignParkingSpace(sameSpace));

        assertSpace(originalSpace);
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertActiveSession();
    }

    @Test
    void reassignParkingSpace_whenCompleted_rejectsWithoutChangingSession() {
        session.applyExit(EXIT_TIME, PARKING_FEE);
        ParkingSpaceEntity newSpace = new ParkingSpaceEntity(floor, 2, 2);

        assertThrows(IllegalStateException.class,
            () -> session.reassignParkingSpace(newSpace));

        assertSpace(originalSpace);
        assertSessionIdentityUnchanged();
        assertEquals(ORIGINAL_PLATE, session.getPlateNumber());
        assertCompletedSession();
    }

    @Test
    void reassignParkingSpace_afterPlateCorrection_preservesCorrectedPlate() {
        session.updatePlateNumber(NEW_PLATE);
        ParkingSpaceEntity newSpace = new ParkingSpaceEntity(floor, 2, 2);

        session.reassignParkingSpace(newSpace);

        assertSpace(newSpace);
        assertSessionIdentityUnchanged();
        assertEquals(NEW_PLATE, session.getPlateNumber());
        assertActiveSession();
    }
}
