package com.parkflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;

import org.junit.jupiter.api.Test;

import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

class ParkingServiceTest {

    @Test 
    void getSpaceSummary_returnsCorrectSummary() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        SpaceSummary summary = service.getSpaceSummary(1);

        assertEquals(45, summary.totalSpaceCount());
        assertEquals(0, summary.occupiedSpaceCount());
        assertEquals(45, summary.availableSpaceCount());
    }

    @Test 
    void getSpaceSummary_throwsException_whenLotNotFound() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        ParkingException exception = assertThrows(
            ParkingException.class, 
            () -> service.getSpaceSummary(999)
        );

        assertEquals(ParkingFailure.LOT_NOT_FOUND, exception.getFailure());
    }

    @Test 
    void enterVehicle_returnsSessionIdAndUpdatesSpace() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        long sessionId = service.enterVehicle(1, "123가4567");
        SpaceSummary summary = service.getSpaceSummary(1);

        assertTrue(0 < sessionId);
        assertEquals(1,  summary.occupiedSpaceCount());
        assertEquals(44, summary.availableSpaceCount());

    }

    @Test 
    void enterVehicle_throwsException_whenLotNotFound() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.enterVehicle(999, "123가4567")
        );

        assertEquals(ParkingFailure.LOT_NOT_FOUND, exception.getFailure());

    }

    @Test 
    void exitVehicle_returnsDurationAndFee() {
        MutableClock clock = new MutableClock(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        String plateNumber = "123가4567";
        
        ParkingService service = new ParkingService(clock);

        service.enterVehicle(1, plateNumber);

        clock.setInstant(
            Instant.parse("2026-11-05T11:35:00Z")
        );

        ParkingExitResult result = service.exitVehicle(1, plateNumber);
        
        assertEquals(95L, result.parkingDurationMin());
        assertEquals(7000L, result.parkingFeeKrw());

    }

    @Test 
    void exitVehicle_updatesAvailableSpace() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        String plateNumber = "123가4567";

        service.enterVehicle(1, plateNumber);
        SpaceSummary beforeSummary = service.getSpaceSummary(1);
        ParkingExitResult result = service.exitVehicle(1, plateNumber);

        SpaceSummary afterSummary = service.getSpaceSummary(1);

        assertEquals(1, beforeSummary.occupiedSpaceCount());
        assertEquals(44, beforeSummary.availableSpaceCount());
        assertEquals(0, afterSummary.occupiedSpaceCount());
        assertEquals(45, afterSummary.availableSpaceCount());
        assertEquals(0, result.parkingFeeKrw());
        assertEquals(0, result.parkingDurationMin());

    }

    @Test 
    void exitVehicle_throwsException_whenLotNotFound() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        String plateNumber = "123가4567";

        service.enterVehicle(1, plateNumber);

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(999, plateNumber)
        );
        assertEquals(ParkingFailure.LOT_NOT_FOUND, exception.getFailure());

        SpaceSummary summary = service.getSpaceSummary(1);
        assertEquals(1, summary.occupiedSpaceCount());
        assertEquals(44, summary.availableSpaceCount());
    }

    @Test 
    void exitVehicle_throwsException_whenAlreadyExited() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        String plateNumber = "123가4567";

        service.enterVehicle(1, plateNumber);
        service.exitVehicle(1, plateNumber);

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(1, plateNumber)
        );

        assertEquals(ParkingFailure.SESSION_ALREADY_CLOSED, exception.getFailure());

        SpaceSummary summary = service.getSpaceSummary(1);

        assertEquals(45, summary.availableSpaceCount());
        assertEquals(0, summary.occupiedSpaceCount());
    }

    @Test 
    void getParkingSession_returnsActiveSession() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        String plateNumber = "123가4567";

        long sessionId = service.enterVehicle(1, plateNumber);

        ParkingSessionSnapshot snapshot = service.getParkingSession(1, sessionId);

        assertEquals(sessionId, snapshot.sessionId());
        assertEquals(plateNumber, snapshot.plateNumber());
        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), snapshot.entryTime());
        assertNull(snapshot.exitTime());
        assertNull(snapshot.parkingFeeKrw());
    }

    @Test 
    void getParkingSession_throwsException_whenNotFound() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        String plateNumber = "123가4567";

        long sessionId = service.enterVehicle(1, plateNumber);

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.getParkingSession(1, 999L)
        ); 
        assertEquals(ParkingFailure.SESSION_NOT_FOUND, exception.getFailure());
        assertNotEquals(999L, sessionId);
    }

    @Test 
    void getParkingHistory_returnsMultipleSessions() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC);
        ParkingService service = new ParkingService(clock);

        String plateNumber = "123가4567";

        service.enterVehicle(1, plateNumber);
        clock.setInstant(Instant.parse("2026-11-05T11:00:00Z"));
        service.exitVehicle(1, plateNumber);

        clock.setInstant(Instant.parse("2026-11-07T10:00:00Z"));

        service.enterVehicle(1, plateNumber);
        clock.setInstant(Instant.parse("2026-11-07T11:30:00Z"));
        service.exitVehicle(1, plateNumber);

        List<ParkingSessionSnapshot> result = service.getParkingHistory(1, plateNumber);

        assertEquals(2, result.size());

        assertNotEquals(result.get(0).sessionId(), result.get(1).sessionId());
        
        assertEquals(plateNumber, result.get(0).plateNumber());
        assertEquals(plateNumber, result.get(1).plateNumber());

        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), result.get(0).entryTime());
        assertEquals(Instant.parse("2026-11-05T11:00:00Z"), result.get(0).exitTime());

        assertEquals(Instant.parse("2026-11-07T10:00:00Z"), result.get(1).entryTime());
        assertEquals(Instant.parse("2026-11-07T11:30:00Z"), result.get(1).exitTime());

        assertEquals(3000L, result.get(0).parkingFeeKrw());
        assertEquals(6000L, result.get(1).parkingFeeKrw());

    }

    @Test 
    void getParkingHistory_returnsEmptyList() {
        ParkingService service = new ParkingService(Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC));

        String plateNumber = "123가4567";
        List<ParkingSessionSnapshot> res = service.getParkingHistory(1, plateNumber);
        assertTrue(res.isEmpty());
    }   
  
}
