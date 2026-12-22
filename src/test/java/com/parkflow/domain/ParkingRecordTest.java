package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

public class ParkingRecordTest {
    private final ParkingSpace space = 
        new ParkingSpace(1, 1, 1);

    private static final Clock ENTRY_CLOCK = Clock.fixed(
        Instant.parse("2026-11-05T10:00:00Z"), 
        ZoneOffset.UTC
    );

    @Test
    void completeExit_updatesExitTimeAndFee() {
        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            ENTRY_CLOCK,
            space
        );

        //Before exit
        assertNull(record.getOut());
        assertNull(record.getFee());   
        
        assertEquals(130, record.getSessionId());
        assertEquals("123가4567", record.getPlateNumber());
        assertEquals(Instant.now(ENTRY_CLOCK), record.getEnter());

        Instant exitClock = Instant.parse("2026-11-05T11:35:00Z");
        long parkingFeeKrw = 7000;
        record.completeExit(exitClock, parkingFeeKrw);

        //after exit
        assertEquals(exitClock, record.getOut());
        assertEquals(parkingFeeKrw, record.getFee());

    }

    @Test
    void  completeExit_throwsException_whenAlreadyExited() {
        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
           ENTRY_CLOCK,
            space
        );

        Instant exitClock = Instant.parse("2026-11-05T11:35:00Z");
        long parkingFeeKrw = 7000;

        record.completeExit(exitClock, parkingFeeKrw);

        Instant exitClock2 = Instant.parse("2026-11-05T11:45:00Z");
        long parkingFeeKrw2 = 8000;

        assertThrows(
            IllegalStateException.class, 
            () -> record.completeExit(exitClock2, parkingFeeKrw2)  
        );

        assertEquals(exitClock, record.getOut());
        assertEquals(parkingFeeKrw, record.getFee());
    }

    @Test
    void completeExit_preservesState_whenFeeIsNegative() {
        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            ENTRY_CLOCK,
            space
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
        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            ENTRY_CLOCK,
            space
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
        ParkingRecord record = new ParkingRecord(
            130,
            "123가4567", 
            ENTRY_CLOCK,
            space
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

    @ParameterizedTest
    @ValueSource(longs = {-130L, 0L})
    void constructor_whenSessionIdIsInvalid_throwsException(long sessionId) {
        assertThrows(
            IllegalArgumentException.class,
            () -> new ParkingRecord(sessionId, "123가4567", ENTRY_CLOCK, space)
        );
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void constructor_whenPlateNumberIsInvalid_throwsException(String plateNumber) {
        assertThrows(
            IllegalArgumentException.class,
            () -> new ParkingRecord(130, plateNumber, ENTRY_CLOCK, space)
        );
    }

    @Test
    void constructor_whenClockIsNull_throwsException() {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingRecord(130L, "123가4567", null, space)
        );
    }

    @Test
    void constructor_whenParkingSpaceIsNull_throwsException() {
        assertThrows(
            IllegalArgumentException.class, 
            () -> new ParkingRecord(130L, "123가4567", ENTRY_CLOCK, null)
        );
    }

    @Test
    void constructor_preserveParkingSpaceReference() {
        ParkingRecord record = new ParkingRecord(130L, "123가4567", ENTRY_CLOCK, space);

        assertSame(
            space, 
            record.getParkingSpace()
        );
    }

    @Test
    void completeExit_whenExitTimeEqualsEntryTimeAndFeeIsZero_succeeds() {
        Instant exitTime = Instant.parse("2026-11-05T10:00:00Z");
        ParkingRecord record = new ParkingRecord(130L, "123가4567", ENTRY_CLOCK, space);

        record.completeExit(exitTime, 0);

        assertEquals(record.getEnter(), record.getOut());
        assertEquals(0, record.getFee());
    }
    @Test
    void restore_whenSessionIsActive_preservesActiveState() {
        Instant entryTime = Instant.now(ENTRY_CLOCK);

        ParkingRecord record = ParkingRecord.restore(
            130L,
            "123가4567",
            entryTime,
            null,
            null,
            space
        );

        assertEquals(130L, record.getSessionId());
        assertEquals("123가4567", record.getPlateNumber());
        assertEquals(entryTime, record.getEnter());
        assertNull(record.getOut());
        assertNull(record.getFee());
        assertSame(space, record.getParkingSpace());
    }

    @Test
    void restore_whenSessionIsCompleted_preservesAllFields() {
        Instant entryTime = Instant.now(ENTRY_CLOCK);
        Instant exitTime = Instant.parse("2026-11-05T11:35:00Z");
        Long parkingFeeKrw = 7000L;

        ParkingRecord record = ParkingRecord.restore(
            130L,
            "123가4567",
            entryTime,
            exitTime,
            parkingFeeKrw,
            space
        );

        assertEquals(130L, record.getSessionId());
        assertEquals("123가4567", record.getPlateNumber());
        assertEquals(entryTime, record.getEnter());
        assertEquals(exitTime, record.getOut());
        assertEquals(parkingFeeKrw, record.getFee());
        assertSame(space, record.getParkingSpace());
    }

    @Test
    void restore_whenParkingFeeIsZero_succeeds() {
        Instant entryTime = Instant.now(ENTRY_CLOCK);

        ParkingRecord record = ParkingRecord.restore(
            130L,
            "123가4567",
            entryTime,
            entryTime,
            0L,
            space
        );

        assertEquals(entryTime, record.getOut());
        assertEquals(0L, record.getFee());
    }

    @Test
    void restore_whenEntryTimeIsNull_throwsException() {
        assertThrows(
            IllegalArgumentException.class,
            () -> ParkingRecord.restore(
                130L,
                "123가4567",
                null,
                null,
                null,
                space
            )
        );
    }

    @Test
    void restore_whenOnlyExitTimeIsNull_throwsException() {
        assertThrows(
            IllegalArgumentException.class,
            () -> ParkingRecord.restore(
                130L,
                "123가4567",
                Instant.now(ENTRY_CLOCK),
                null,
                7000L,
                space
            )
        );
    }

    @Test
    void restore_whenOnlyParkingFeeIsNull_throwsException() {
        Instant exitTime = Instant.parse("2026-11-05T11:35:00Z");

        assertThrows(
            IllegalArgumentException.class,
            () -> ParkingRecord.restore(
                130L,
                "123가4567",
                Instant.now(ENTRY_CLOCK),
                exitTime,
                null,
                space
            )
        );
    }

    @ParameterizedTest
    @ValueSource(longs = {-1L, -7000L})
    void restore_whenParkingFeeIsNegative_throwsException(
        long parkingFeeKrw
    ) {
        Instant exitTime = Instant.parse("2026-11-05T11:35:00Z");

        assertThrows(
            IllegalArgumentException.class,
            () -> ParkingRecord.restore(
                130L,
                "123가4567",
                Instant.now(ENTRY_CLOCK),
                exitTime,
                parkingFeeKrw,
                space
            )
        );
    }

    @Test
    void restore_whenExitTimeIsBeforeEntryTime_throwsException() {
        Instant exitTime = Instant.parse("2026-11-05T09:35:00Z");

        assertThrows(
            IllegalArgumentException.class,
            () -> ParkingRecord.restore(
                130L,
                "123가4567",
                Instant.now(ENTRY_CLOCK),
                exitTime,
                7000L,
                space
            )
        );
    }
}