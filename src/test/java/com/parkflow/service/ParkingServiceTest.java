package com.parkflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.SpaceSummary;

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

        assertThrows(
            NoSuchElementException.class, 
            () -> service.getSpaceSummary(999)
        );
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

        assertThrows(
            NoSuchElementException.class,
            () -> service.enterVehicle(999, "123가4567")
        );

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

        assertThrows(
            NoSuchElementException.class,
            () -> service.exitVehicle(999, plateNumber)
        );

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

        assertThrows(
            IllegalStateException.class,
            () -> service.exitVehicle(1, plateNumber)
        );

        SpaceSummary summary = service.getSpaceSummary(1);

        assertEquals(45, summary.availableSpaceCount());
        assertEquals(0, summary.occupiedSpaceCount());
    }
    
}
