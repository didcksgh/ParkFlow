package com.parkflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.domain.Vehicle;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

class ParkingServiceTest {
    private static final int LOT_ID = 1;
    private static final int UNKNOWN_LOT_ID = 999;
    private static final String PLATE_NUMBER = "123가4567";
    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-11-05T10:00:00Z"),
        ZoneOffset.UTC
    );

    private final ParkingLot lot = mock(ParkingLot.class);
    private final ParkingService service = new ParkingService(
        CLOCK, Map.of(LOT_ID, lot)
    );

    // Successful delegation and return values

    @Test
    void getSpaceSummary_returnsSummaryFromLot() {
        SpaceSummary expected = new SpaceSummary(45, 5, 40);
        when(lot.getSpaceSummary()).thenReturn(expected);

        SpaceSummary actual = service.getSpaceSummary(LOT_ID);

        assertEquals(expected, actual);
        verify(lot).getSpaceSummary();
    }

    @Test
    void enterVehicle_delegatesEntryAndReturnsResult() {
        ParkingEntryResult expected = new ParkingEntryResult(42L, 2, 3);
        when(lot.enter(any(Vehicle.class), same(CLOCK))).thenReturn(expected);

        ParkingEntryResult actual = service.enterVehicle(LOT_ID, PLATE_NUMBER);

        assertEquals(expected, actual);
        verify(lot).enter(
            argThat(car -> car != null && PLATE_NUMBER.equals(car.getPlateNumber())),
            same(CLOCK)
        );
    }

    @Test
    void exitVehicle_delegatesExitAndReturnsResult() {
        ParkingExitResult expected = new ParkingExitResult(95L, 7000L);
        when(lot.exit(any(Vehicle.class), same(CLOCK))).thenReturn(expected);

        ParkingExitResult actual = service.exitVehicle(LOT_ID, PLATE_NUMBER);

        assertEquals(expected, actual);
        verify(lot).exit(
            argThat(car -> car != null && PLATE_NUMBER.equals(car.getPlateNumber())),
            same(CLOCK)
        );
    }

    @Test
    void getParkingSession_returnsSnapshotFromLot() {
        long sessionId = 42L;
        ParkingSessionSnapshot expected = new ParkingSessionSnapshot(
            sessionId, PLATE_NUMBER, CLOCK.instant(), null, null, 2, 3
        );
        when(lot.getParkingSession(sessionId)).thenReturn(expected);

        ParkingSessionSnapshot actual = service.getParkingSession(LOT_ID, sessionId);

        assertEquals(expected, actual);
        verify(lot).getParkingSession(sessionId);
    }

    @Test
    void getParkingHistory_returnsHistoryFromLot() {
        List<ParkingSessionSnapshot> expected = List.of(
            new ParkingSessionSnapshot(
                41L, PLATE_NUMBER, CLOCK.instant().minusSeconds(3600),
                CLOCK.instant(), 3000L, 1, 2
            ),
            new ParkingSessionSnapshot(
                42L, PLATE_NUMBER, CLOCK.instant().plusSeconds(60),
                null, null, 2, 3
            )
        );
        when(lot.getParkingHistory(PLATE_NUMBER)).thenReturn(expected);

        List<ParkingSessionSnapshot> actual = service.getParkingHistory(LOT_ID, PLATE_NUMBER);

        assertEquals(expected, actual);
        verify(lot).getParkingHistory(PLATE_NUMBER);
    }

    @Test
    void getFloorSummaries_returnsSummariesFromLot() {
        List<FloorSummary> expected = List.of(
            new FloorSummary(1, new SpaceSummary(2, 2, 0)),
            new FloorSummary(2, new SpaceSummary(3, 1, 2))
        );
        when(lot.getFloorSummaries()).thenReturn(expected);

        List<FloorSummary> actual = service.getFloorSummaries(LOT_ID);

        assertEquals(expected, actual);
        verify(lot).getFloorSummaries();
    }

    @Test
    void getFloorSpaces_returnsSpacesFromLot() {
        int floorNumber = 2;
        List<ParkingSpaceSnapshot> expected = List.of(
            new ParkingSpaceSnapshot(3, floorNumber, 1, ParkingSpaceState.OCCUPIED),
            new ParkingSpaceSnapshot(4, floorNumber, 2, ParkingSpaceState.AVAILABLE)
        );
        when(lot.getFloorSpaces(floorNumber)).thenReturn(expected);

        List<ParkingSpaceSnapshot> actual = service.getFloorSpaces(LOT_ID, floorNumber);

        assertEquals(expected, actual);
        verify(lot).getFloorSpaces(floorNumber);
    }

    // Missing parking lot: representative query and both mutation paths

    @Test
    void getSpaceSummary_whenLotNotFound_throwsException() {
        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.getSpaceSummary(UNKNOWN_LOT_ID)
        );

        assertEquals(ParkingFailure.LOT_NOT_FOUND, exception.getFailure());
        verifyNoInteractions(lot);
    }

    @Test
    void enterVehicle_whenLotNotFound_throwsException() {
        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.enterVehicle(UNKNOWN_LOT_ID, PLATE_NUMBER)
        );

        assertEquals(ParkingFailure.LOT_NOT_FOUND, exception.getFailure());
        verifyNoInteractions(lot);
    }

    @Test
    void exitVehicle_whenLotNotFound_throwsException() {
        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(UNKNOWN_LOT_ID, PLATE_NUMBER)
        );

        assertEquals(ParkingFailure.LOT_NOT_FOUND, exception.getFailure());
        verifyNoInteractions(lot);
    }

    // Domain exception propagation

    @Test
    void exitVehicle_propagatesDomainException() {
        ParkingException expected = new ParkingException(
            ParkingFailure.SESSION_ALREADY_CLOSED, "Parking session already exited."
        );
        when(lot.exit(any(Vehicle.class), same(CLOCK))).thenThrow(expected);

        ParkingException actual = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(LOT_ID, PLATE_NUMBER)
        );

        assertSame(expected, actual);
    }

    @Test
    void getParkingSession_propagatesDomainException() {
        long sessionId = 999L;
        ParkingException expected = new ParkingException(
            ParkingFailure.SESSION_NOT_FOUND, "Parking session not found: " + sessionId
        );
        when(lot.getParkingSession(sessionId)).thenThrow(expected);

        ParkingException actual = assertThrows(
            ParkingException.class,
            () -> service.getParkingSession(LOT_ID, sessionId)
        );

        assertSame(expected, actual);
    }

    // Lot routing (no domain state or allocation algorithm involved)

    @Test
    void enterVehicle_delegatesToRequestedLotOnly() {
        int otherLotId = 2;
        ParkingLot otherLot = mock(ParkingLot.class);
        ParkingService multiLotService = new ParkingService(
            CLOCK, Map.of(LOT_ID, lot, otherLotId, otherLot)
        );
        ParkingEntryResult expected = new ParkingEntryResult(73L, 1, 4);
        when(otherLot.enter(any(Vehicle.class), same(CLOCK))).thenReturn(expected);

        ParkingEntryResult actual = multiLotService.enterVehicle(otherLotId, PLATE_NUMBER);

        assertEquals(expected, actual);
        verify(otherLot).enter(
            argThat(car -> car != null && PLATE_NUMBER.equals(car.getPlateNumber())),
            same(CLOCK)
        );
        verifyNoInteractions(lot);
    }
}