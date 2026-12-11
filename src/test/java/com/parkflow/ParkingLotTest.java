package com.parkflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.Vehicle;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

class ParkingLotTest {
    @Test 
    void shouldParkVehicleSuccessfully() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 10);

        Vehicle car = new Vehicle("ABC123");

        Clock entryTime = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        //Act
        lot.enter(car, entryTime);

        //Assert
        assertTrue(lot.searchCar("ABC123"));
    }

    @Test
    void shouldRejectVehicleWhenParkingLotIsFull() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car1 = new Vehicle("ABC123");
        Vehicle car2 = new Vehicle("ABC456");

        Clock entryTime = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"), 
            ZoneOffset.UTC
        );

        //Act
        lot.enter(car1, entryTime);
        
        //Assert
        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.enter(car2, entryTime)
        );
        assertEquals(ParkingFailure.LOT_FULL, exception.getFailure());
        assertFalse(lot.searchCar("ABC456"));
    }

    @Test
    void shouldExitVehicleSuccessfully() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car = new Vehicle("ABC123");

        Clock entryTime = Clock.fixed(
            Instant.parse("2016-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        Clock exitTime = Clock.fixed(
            Instant.parse("2016-11-05T10:41:00Z"),
            ZoneOffset.UTC
        );

        //Act
        lot.enter(car, entryTime);
        long fee = lot.exit(car, exitTime).parkingFeeKrw();
        
        //Assert
        assertEquals(
            2000,
            fee
        );
        assertFalse(lot.searchCar("ABC123"));
        assertEquals(
            1,
            lot.getavailableSpace()
        );
    }

    @Test 
    void shouldRejectExitTimeEarlierThanEntryTime() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car = new Vehicle("ABC123");

        Clock entryTime = Clock.fixed(
            Instant.parse("2016-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        Clock exitTime1 = Clock.fixed(
            Instant.parse("2016-11-05T09:50:00Z"),
            ZoneOffset.UTC
        );
        
        Clock exitTime2 = Clock.fixed(
            Instant.parse("2016-11-05T10:41:00Z"),
            ZoneOffset.UTC
        );

        //Act
        lot.enter(car, entryTime);
        
        //Assert
        assertThrows(
            IllegalArgumentException.class,
            () -> lot.exit(car, exitTime1)
        );
        assertTrue(lot.searchCar("ABC123"));
        assertEquals(0, lot.getavailableSpace());

        //Act
        long fee = lot.exit(car, exitTime2).parkingFeeKrw();

        //Assert
        assertFalse(lot.searchCar("ABC123"));
        assertEquals(2000, fee);
        assertEquals(1, lot.getavailableSpace());
    }

    @ParameterizedTest 
    @CsvSource ({
        "29, 0, 0",
        "30, 0, 0",
        "30, 59, 0",
        "31, 0, 1000",
        "40, 0, 1000",
        "40, 59, 1000",
        "41, 0, 2000",
        "50, 0, 2000",
        "51, 0, 3000"
    })
    void shouldCalculateParkingFee(long minutes, long seconds, long expectedFee) {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car = new Vehicle("ABC123");
        Instant entry = Instant.parse("2016-11-05T10:00:00Z");
        Instant exit = entry.plusSeconds(seconds + 60 * minutes);

        Clock entryTime = Clock.fixed(
            entry,
            ZoneOffset.UTC
        );

        Clock exitTime = Clock.fixed(
            exit,
            ZoneOffset.UTC
        );

        //Action
        lot.enter(car, entryTime);
        long fee = lot.exit(car, exitTime).parkingFeeKrw();

        //Assert
        assertEquals(expectedFee, fee);
    }
    @Test 
    void shouldAllowVehicleToReenterAfterExit() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car = new Vehicle("ABC123");
        Clock entryTime1 = Clock.fixed(
            Instant.parse("2016-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        Clock exitTime1 = Clock.fixed(
            Instant.parse("2016-11-05T10:41:00Z"),
            ZoneOffset.UTC
        );

        Clock entryTime2 = Clock.fixed(
            Instant.parse("2016-11-05T11:00:00Z"),
            ZoneOffset.UTC
        );

        Clock exitTime2 = Clock.fixed(
            Instant.parse("2016-11-05T11:20:00Z"),
            ZoneOffset.UTC
        );

        //Act
        lot.enter(car, entryTime1);
        long fee1 = lot.exit(car, exitTime1).parkingFeeKrw();

        //Assert
        assertFalse(lot.searchCar("ABC123"));
        assertEquals(2000, fee1);
        assertEquals(1, lot.getavailableSpace());

        //Act
        lot.enter(car, entryTime2);

        //Assert
        assertTrue(lot.searchCar("ABC123"));
        assertEquals(0, lot.getavailableSpace());

        //Act
        long fee2 = lot.exit(car, exitTime2).parkingFeeKrw();

        //Assert
        assertFalse(lot.searchCar("ABC123"));
        assertEquals(0, fee2);
        assertEquals(1, lot.getavailableSpace());
    }

    @Test
    void shouldUpdateFloorCapacity() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        //Act
        lot.setFloorSpace(1, 15);

        //Assert
        assertEquals(15, lot.getTotalSpace());
    }

    @Test
    void shouldRejectInvalidTotalFloor() {
        //Assert
        assertThrows(
            IllegalArgumentException.class,
            () -> new ParkingLot(0)
        );
    }

    @ParameterizedTest 
    @CsvSource ({
        "2, 1",
        "-1, 1"
    })
    void shouldRejectInvalidFloorNumber(int floor, int space) {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        
        //Assert
        assertThrows(
            IllegalArgumentException.class,
            () -> lot.setFloorSpace(floor, space)
        );
    }

    @Test 
    void shouldRejectNegativeCapacity() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        
        //Assert
        assertThrows(
            IllegalArgumentException.class,
            () -> lot.setFloorSpace(1, -1)
        );
        assertEquals(0, lot.getTotalSpace());
    }

    @Test 
    void shouldRejectCapacityChangeWhenOccupied() {
        //Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car = new Vehicle("ABC123");

        Clock entryTime = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        //Act
        lot.enter(car, entryTime);

        //Assert
        assertThrows(
            IllegalStateException.class,
            () -> lot.setFloorSpace(1, 2)
        );
        assertEquals(1, lot.getTotalSpace());
    }

    @Test
    void getParkingSession_returnsActiveSession() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 10);

        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        long sessionId = lot.enter(
            new Vehicle("123가4567"),
            entryClock
        );

        ParkingSessionSnapshot snapShot = lot.getParkingSession(sessionId);

        assertEquals(sessionId, snapShot.sessionId());
        assertEquals("123가4567", snapShot.plateNumber());
        assertEquals(Instant.now(entryClock), snapShot.entryTime());
        assertNull(snapShot.exitTime());
        assertNull(snapShot.parkingFeeKrw());
    }

    @Test
    void getParkingSession_returnsClosedSession() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 10);

        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        long sessionId = lot.enter(
            new Vehicle("123가4567"),
            entryClock
        );

        Clock exitClock = Clock.fixed(
            Instant.parse("2026-11-05T11:35:00Z"), 
            ZoneOffset.UTC
        );

        ParkingExitResult result = lot.exit(sessionId, exitClock);

        assertEquals(7000L, result.parkingFeeKrw());
        assertEquals(95L, result.parkingDurationMin());

        ParkingSessionSnapshot snapShot = lot.getParkingSession(sessionId);

        assertEquals(sessionId, snapShot.sessionId());
        assertEquals("123가4567", snapShot.plateNumber());
        assertEquals(Instant.now(entryClock), snapShot.entryTime());
        assertEquals(Instant.now(exitClock), snapShot.exitTime());
        assertEquals(Long.valueOf(7000L), snapShot.parkingFeeKrw());
    }

    @Test
    void getParkingSession_throwsException_whenNotFound() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1,10);
        ParkingException exception = assertThrows(
            ParkingException.class, 
            () -> lot.getParkingSession(999L)
        );
        assertEquals(ParkingFailure.SESSION_NOT_FOUND, exception.getFailure());
    }

    @Test
    void getParkingSession_returnsIndependentSnapshot() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 10);

        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        long sessionId = lot.enter(
            new Vehicle("123가4567"),
            entryClock
        );

        ParkingSessionSnapshot snapShotBeforeExit = lot.getParkingSession(sessionId);

        Clock exitClock = Clock.fixed(
            Instant.parse("2026-11-05T11:35:00Z"), 
            ZoneOffset.UTC
        );

        ParkingExitResult result = lot.exit(sessionId, exitClock);

        assertEquals(7000L, result.parkingFeeKrw());
        assertEquals(95L, result.parkingDurationMin());

        ParkingSessionSnapshot snapShotAfterExit = lot.getParkingSession(sessionId);

        assertNull(snapShotBeforeExit.exitTime());
        assertNull(snapShotBeforeExit.parkingFeeKrw());

        assertEquals(Instant.now(exitClock), snapShotAfterExit.exitTime());
        assertEquals(Long.valueOf(7000L), snapShotAfterExit.parkingFeeKrw());
    }

    @Test
    void getParkingHistory_returnsEmptyList_whenNoHistory() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 10);

        assertTrue(lot.getParkingHistory("123가4567").isEmpty());
    }

    @Test
    void getParkingHistory_returnsMultipleSessions() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 10);

        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        long sessionId = lot.enter(
            new Vehicle("123가4567"),
            entryClock
        );

        Clock exitClock = Clock.fixed(
            Instant.parse("2026-11-05T11:35:00Z"), 
            ZoneOffset.UTC
        );

        lot.exit(sessionId, exitClock);

        Clock entryClock2 = Clock.fixed(
            Instant.parse("2026-11-06T14:00:00Z"),
            ZoneOffset.UTC
        );

        long sessionId2 = lot.enter(
            new Vehicle("123가4567"),
            entryClock2
        );

        List<ParkingSessionSnapshot> snapshots = lot.getParkingHistory("123가4567");
        
        assertEquals(2, snapshots.size());
        assertEquals(sessionId, snapshots.get(0).sessionId());
        assertEquals(sessionId2, snapshots.get(1).sessionId());
        assertTrue(snapshots.get(0).entryTime().isBefore(snapshots.get(1).entryTime()));
        assertEquals(Instant.now(exitClock), snapshots.get(0).exitTime());
        assertEquals(Long.valueOf(7000L), snapshots.get(0).parkingFeeKrw());
        assertNull(snapshots.get(1).exitTime());
        assertNull(snapshots.get(1).parkingFeeKrw());
    }

    
    @Test
    void concurrentEntry_doesNotExceedCapacity() throws Exception {
        // Arrange
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        Vehicle car1 = new Vehicle("123가4567");
        Vehicle car2 = new Vehicle("123나4567");

        ExecutorService executor = Executors.newFixedThreadPool(2);

        // Both workers must be ready before starting.
        CountDownLatch readyGate = new CountDownLatch(2);
        CountDownLatch startGate = new CountDownLatch(1);

        try {
            // Act
            Future<Long> future1 = executor.submit(() -> {
                readyGate.countDown();
                startGate.await();
                return lot.enter(car1, entryClock);
            });

            Future<Long> future2 = executor.submit(() -> {
                readyGate.countDown();
                startGate.await();
                return lot.enter(car2, entryClock);
            });

            // Wait until both workers reach the start gate.
            assertTrue(readyGate.await(5, TimeUnit.SECONDS));

            // Release both workers.
            startGate.countDown();

            int successCount = 0;
            int failureCount = 0;

            for (Future<Long> future : List.of(future1, future2)) {
                try {
                    long sessionId = future.get(5, TimeUnit.SECONDS);

                    assertTrue(sessionId > 0);

                    ParkingSessionSnapshot snapshot =
                        lot.getParkingSession(sessionId);

                    assertNull(snapshot.exitTime());
                    successCount++;

                } catch (ExecutionException e) {
                    ParkingException exception = assertInstanceOf(
                        ParkingException.class,
                        e.getCause()
                    );

                    assertEquals(ParkingFailure.LOT_FULL, exception.getFailure());
                    failureCount++;
                }
            }

            // Assert
            assertEquals(1, successCount);
            assertEquals(1, failureCount);
            assertEquals(0, lot.getavailableSpace());

        } finally {
            // Release waiting workers even if the test fails.
            startGate.countDown();
            executor.shutdownNow();
        }
    }

    
    @Test
    void concurrentEntry_generatesUniqueSessionIds() throws Exception {
        // Arrange
        int vehicleCount = 10;

        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 20);

        Clock entryClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        ExecutorService executor =
            Executors.newFixedThreadPool(vehicleCount);

        CountDownLatch readyGate = new CountDownLatch(vehicleCount);
        CountDownLatch startGate = new CountDownLatch(1);

        try {
            List<Future<Long>> futures = new ArrayList<>();

            // Submit 10 entry requests.
            for (int i = 0; i < vehicleCount; i++) {
                final String plateNumber =
                    String.format("123가%04d", i);

                Future<Long> future = executor.submit(() -> {
                    readyGate.countDown();
                    startGate.await();

                    return lot.enter(
                        new Vehicle(plateNumber),
                        entryClock
                    );
                });

                futures.add(future);
            }

            // Ensure all workers are ready.
            assertTrue(readyGate.await(5, TimeUnit.SECONDS));

            // Release all workers.
            startGate.countDown();

            Set<Long> sessionIds = new HashSet<>();

            for (Future<Long> future : futures) {
                long sessionId = future.get(5, TimeUnit.SECONDS);

                assertTrue(sessionId > 0);

                // add() returns false if the ID already exists.
                assertTrue(
                    sessionIds.add(sessionId),
                    "Duplicate session ID: " + sessionId
                );
            }

            // Assert
            assertEquals(vehicleCount, sessionIds.size());
            assertEquals(10, lot.getavailableSpace());

            // Verify each session is stored and active.
            for (long sessionId : sessionIds) {
                ParkingSessionSnapshot snapshot =
                    lot.getParkingSession(sessionId);

                assertEquals(sessionId, snapshot.sessionId());
                assertNull(snapshot.exitTime());
                assertNull(snapshot.parkingFeeKrw());
            }

        } finally {
            startGate.countDown();
            executor.shutdownNow();
        }
    }

    @Test 
    void exit_whenPlateHasNoHistory_throwsSessionNotFound() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1,1);

        Vehicle car = new Vehicle("123가4567");

        Clock exitClock = Clock.fixed(
            Instant.parse("2026-11-05T11:00:00Z"), 
            ZoneOffset.UTC
        );

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.exit(car, exitClock)
        );

        assertEquals(ParkingFailure.SESSION_NOT_FOUND, exception.getFailure());

        assertEquals(1, lot.getavailableSpace());
    }

    @Test 
    void exit_whenAlreadyExited_throwsSessionAlreadyClosed() {
        ParkingLot lot = new ParkingLot(1);
        lot.setFloorSpace(1, 1);

        Vehicle car = new Vehicle("123가4567");

        Clock enterClock = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );

        long sessionId = lot.enter(car, enterClock);

        Clock exitClock = Clock.fixed(
            Instant.parse("2026-11-05T11:30:00Z"), 
            ZoneOffset.UTC
        );

        lot.exit(car, exitClock);

         Clock exitClock2 = Clock.fixed(
            Instant.parse("2026-11-05T11:35:00Z"), 
            ZoneOffset.UTC
        );

        ParkingException exception = assertThrows(
            ParkingException.class, 
            () -> lot.exit(car, exitClock2)
        );

        ParkingSessionSnapshot snapshot = lot.getParkingSession(sessionId);

        assertEquals(ParkingFailure.SESSION_ALREADY_CLOSED, exception.getFailure());
        assertEquals(1, lot.getavailableSpace());
        assertEquals(Instant.now(exitClock), snapshot.exitTime());
        assertEquals(6000L, snapshot.parkingFeeKrw());
        assertFalse(lot.searchCar(car.getPlateNumber()));

    }

}