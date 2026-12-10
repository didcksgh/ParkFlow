package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

public class ParkingRecordTest {
    @Test
    void completeExit_updatesExitTimeAndFee() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            entryClock
        );

        //Before exit
        assertNull(record.getOut());
        assertNull(record.getFee());   
        
        assertEquals(130, record.getSessionId());
        assertEquals("123가4567", record.getPlateNumber());
        assertEquals(Instant.now(entryClock), record.getEnter());

        Instant exitClock = Instant.parse("2026-11-05T11:35:00Z");
        long parkingFeeKrw = 7000;
        record.completeExit(exitClock, parkingFeeKrw);

        //after exit
        assertEquals(exitClock, record.getOut());
        assertEquals(parkingFeeKrw, record.getFee());

    }

    @Test
    void  completeExit_throwsException_whenAlreadyExited() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            entryClock
        );

        Instant exitClock = Instant.parse("2026-11-05T11:35:00Z");
        long parkingFeeKrw = 7000;

        record.completeExit(exitClock, parkingFeeKrw);

        assertThrows(
            IllegalStateException.class, 
            () -> record.completeExit(exitClock, parkingFeeKrw)  
        );


    }

    @Test
    void completeExit_preservesState_whenFeeIsNegative() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            entryClock
        );

        Instant exitClock = Instant.parse("2026-11-05T11:35:00Z");
        long parkingFeeKrw = -7000;

        assertThrows(
            IllegalArgumentException.class, 
            () -> record.completeExit(exitClock, parkingFeeKrw)   
        );

        assertNull(record.getOut());
        assertNull(record.getFee());

    }

    @Test
    void completeExit_preservesState_whenExitTimeIsNull() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            entryClock
        );

        long parkingFeeKrw = 7000;

        assertThrows(
            IllegalArgumentException.class, 
            () -> record.completeExit(null, parkingFeeKrw)   
        );

        assertNull(record.getOut());
        assertNull(record.getFee());

    }

    @Test
    void completeExit_preservesState_whenExitTimeIsBeforeEnterTime() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            entryClock
        );

        Instant exitClock = Instant.parse("2026-11-05T09:35:00Z");
        long parkingFeeKrw = 7000;

        assertThrows(
            IllegalArgumentException.class, 
            () -> record.completeExit(exitClock, parkingFeeKrw)   
        );

        assertNull(record.getOut());
        assertNull(record.getFee());    
    }

    @Test
    void whenSessionIdIsNegative() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> new ParkingRecord(-130, "123가4567", entryClock)
        );
    }

    @Test
    void whenPlateNumberIsNull() {
        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> new ParkingRecord(130, null, entryClock)
        );
    }
}
