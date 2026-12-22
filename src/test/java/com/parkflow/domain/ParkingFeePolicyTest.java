package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ParkingFeePolicyTest {

    private static final Instant ENTRY_TIME =
            Instant.parse("2026-01-01T10:00:00Z");

    @ParameterizedTest
    @CsvSource({
        "0, 0",
        "1, 0",
        "29, 0",
        "30, 0",
        "31, 1000",
        "39, 1000",
        "40, 1000",
        "41, 2000",
        "50, 2000",
        "51, 3000",
        "60, 3000",
        "95, 7000",
        "1440, 141000"
    })
    void calculateFeeReturnsExpectedFee(
            long parkingMinutes, long expectedFee) {

        Instant exitTime = ENTRY_TIME.plus(
                parkingMinutes, ChronoUnit.MINUTES);

        long actualFee = ParkingFeePolicy.calculateFee(
                ENTRY_TIME, exitTime);

        assertEquals(expectedFee, actualFee);
    }

    @ParameterizedTest
    @CsvSource({
        "1799, 0",
        "1800, 0",
        "1801, 0",
        "1859, 0",
        "1860, 1000",
        "2400, 1000",
        "2459, 1000",
        "2460, 2000"
    })
    void calculateFeeTruncatesPartialMinutes(
            long parkingSeconds, long expectedFee) {

        Instant exitTime = ENTRY_TIME.plusSeconds(parkingSeconds);

        long actualFee = ParkingFeePolicy.calculateFee(
                ENTRY_TIME, exitTime);

        assertEquals(expectedFee, actualFee);
    }

    @Test
    void calculateFeeThrowsExceptionWhenEntryTimeIsNull() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ParkingFeePolicy.calculateFee(null, ENTRY_TIME)
        );
    }

    @Test
    void calculateFeeThrowsExceptionWhenExitTimeIsNull() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ParkingFeePolicy.calculateFee(ENTRY_TIME, null)
        );
    }

    @Test
    void calculateFeeThrowsExceptionWhenBothTimesAreNull() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ParkingFeePolicy.calculateFee(null, null)
        );
    }

    @Test
    void calculateFeeThrowsExceptionWhenExitTimeIsBeforeEntryTime() {
        Instant exitTime = ENTRY_TIME.minusSeconds(1);

        assertThrows(
                IllegalArgumentException.class,
                () -> ParkingFeePolicy.calculateFee(ENTRY_TIME, exitTime)
        );
    }
}