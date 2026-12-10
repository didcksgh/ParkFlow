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
    
}
