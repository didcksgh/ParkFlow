package com.parkflow.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
import org.junit.jupiter.params.provider.ValueSource;

import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

class ParkingLotTest {
    private static final Clock ENTRY_CLOCK = Clock.fixed(
        Instant.parse("2026-11-05T10:00:00Z"),
        ZoneOffset.UTC
    );
    private static final Vehicle CAR = new Vehicle("123가4567");
    private static final Vehicle OTHER_CAR = new Vehicle("123나4567");

    private ParkingLot createLot(List<Integer> floorCapacities) {
        return new ParkingLot(floorCapacities, new SequentialAllocationStrategy());
    }

    private Clock clockAfterMinutes(long minutes) {
        return Clock.fixed(ENTRY_CLOCK.instant().plusSeconds(minutes * 60), ZoneOffset.UTC);
    }

    // 10.6.1 — Constructor

    @Test
    void constructor_shouldInitializeAllSpacesAsAvailable() {
        ParkingLot lot = createLot(List.of(15, 15, 15));

        assertEquals(new SpaceSummary(45, 0, 45), lot.getSpaceSummary());
    }

    @Test
    void constructor_shouldAcceptDifferentFloorCapacities() {
        ParkingLot lot = createLot(List.of(2, 0, 3));

        assertEquals(new SpaceSummary(5, 0, 5), lot.getSpaceSummary());
        assertEquals(List.of(
            new FloorSummary(1, new SpaceSummary(2, 0, 2)),
            new FloorSummary(2, new SpaceSummary(0, 0, 0)),
            new FloorSummary(3, new SpaceSummary(3, 0, 3))
        ), lot.getFloorSummaries());
        assertTrue(lot.getFloorSpaces(2).isEmpty());
    }

    @Test
    void constructor_shouldAcceptEmptyList() {
        ParkingLot lot = createLot(List.of());

        assertEquals(new SpaceSummary(0, 0, 0), lot.getSpaceSummary());
        assertTrue(lot.getFloorSummaries().isEmpty());
    }

    @Test
    void constructor_shouldRejectNullFloorCapacities() {
        assertThrows(IllegalArgumentException.class, () -> createLot(null));
    }

    @Test
    void constructor_whenCapacityIsNegative_throwsException() {
        assertThrows(IllegalArgumentException.class, () -> createLot(List.of(1, -2)));
    }

    @Test
    void constructor_shouldRejectNullCapacity() {
        List<Integer> capacities = Arrays.asList(15, null);

        assertThrows(IllegalArgumentException.class, () -> createLot(capacities));
    }

    @Test
    void constructor_shouldRejectNullAllocationStrategy() {
        assertThrows(IllegalArgumentException.class, () -> new ParkingLot(List.of(15), null));
    }

    @Test
    void constructor_shouldGenerateUniqueSpaceIds() {
        ParkingLot lot = createLot(List.of(2, 0, 3));
        Set<Integer> spaceIds = new HashSet<>();

        for (int floorNumber = 1; floorNumber <= 3; floorNumber++) {
            for (ParkingSpaceSnapshot snapshot : lot.getFloorSpaces(floorNumber)) {
                assertTrue(snapshot.spaceId() > 0);
                assertTrue(spaceIds.add(snapshot.spaceId()));
            }
        }
        assertEquals(5, spaceIds.size());
    }

    // 10.6.2 — Entry

    @Test
    void enter_shouldParkVehicleSuccessfully() {
        ParkingLot lot = createLot(List.of(3, 3));

        ParkingEntryResult result = lot.enter(CAR, ENTRY_CLOCK);
        ParkingSessionSnapshot snapshot = lot.getParkingSession(result.sessionId());

        assertTrue(result.sessionId() > 0);
        assertEquals(1, result.floorNumber());
        assertEquals(1, result.spaceNumber());
        assertEquals(result.floorNumber(), snapshot.floorNumber());
        assertEquals(result.spaceNumber(), snapshot.spaceNumber());
        assertEquals(ParkingSpaceState.OCCUPIED, lot.getFloorSpaces(1).get(0).currentState());
        assertEquals(new SpaceSummary(6, 1, 5), lot.getSpaceSummary());
    }

    @Test
    void enter_shouldRejectVehicleWhenParkingLotIsFull() {
        ParkingLot lot = createLot(List.of(1));
        ParkingEntryResult entry = lot.enter(CAR, ENTRY_CLOCK);
        SpaceSummary beforeSummary = lot.getSpaceSummary();
        ParkingSessionSnapshot beforeSession = lot.getParkingSession(entry.sessionId());

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.enter(OTHER_CAR, clockAfterMinutes(10))
        );

        assertEquals(ParkingFailure.LOT_FULL, exception.getFailure());
        assertEquals(beforeSummary, lot.getSpaceSummary());
        assertEquals(beforeSession, lot.getParkingSession(entry.sessionId()));
        assertTrue(lot.getParkingHistory(OTHER_CAR.getPlateNumber()).isEmpty());
    }

    @Test
    void enter_shouldRejectDuplicateEntry() {
        ParkingLot lot = createLot(List.of(3));
        lot.enter(CAR, ENTRY_CLOCK);
        SpaceSummary beforeSummary = lot.getSpaceSummary();
        List<ParkingSessionSnapshot> beforeHistory = lot.getParkingHistory(CAR.getPlateNumber());

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.enter(new Vehicle(CAR.getPlateNumber()), clockAfterMinutes(10))
        );

        assertEquals(ParkingFailure.VEHICLE_ALREADY_PARKED, exception.getFailure());
        assertEquals(beforeSummary, lot.getSpaceSummary());
        assertEquals(1, beforeHistory.size());
        assertEquals(beforeHistory, lot.getParkingHistory(CAR.getPlateNumber()));
    }

    @Test
    void enter_shouldAllocateSpacesSequentially() {
        ParkingLot lot = createLot(List.of(3));
        List<Vehicle> cars = List.of(CAR, OTHER_CAR, new Vehicle("124가5678"));

        for (int i = 0; i < cars.size(); i++) {
            ParkingEntryResult result = lot.enter(cars.get(i), ENTRY_CLOCK);
            assertEquals(1, result.floorNumber());
            assertEquals(i + 1, result.spaceNumber());
        }

        List<ParkingSpaceSnapshot> spaces = lot.getFloorSpaces(1);
        assertEquals(3, spaces.size());
        for (ParkingSpaceSnapshot snapshot : spaces) {
            assertEquals(ParkingSpaceState.OCCUPIED, snapshot.currentState());
        }
    }

    @Test
    void enter_shouldAllocateNextFloorWhenFirstFloorIsFull() {
        ParkingLot lot = createLot(List.of(2, 2));

        ParkingEntryResult first = lot.enter(CAR, ENTRY_CLOCK);
        ParkingEntryResult second = lot.enter(OTHER_CAR, ENTRY_CLOCK);
        ParkingEntryResult third = lot.enter(new Vehicle("123다4567"), ENTRY_CLOCK);

        assertEquals(1, first.floorNumber());
        assertEquals(1, second.floorNumber());
        assertEquals(2, third.floorNumber());
        assertEquals(1, third.spaceNumber());
    }

    @Test
    void enter_shouldSkipEmptyFloor() {
        ParkingLot lot = createLot(List.of(0, 3));

        ParkingEntryResult result = lot.enter(CAR, ENTRY_CLOCK);

        assertEquals(2, result.floorNumber());
        assertEquals(1, result.spaceNumber());
        assertEquals(ParkingSpaceState.OCCUPIED, lot.getFloorSpaces(2).get(0).currentState());
        assertTrue(lot.getFloorSpaces(1).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void enter_shouldRejectVehicleWhenLotHasNoSpaces(int floorCount) {
        ParkingLot lot = createLot(floorCount == 0 ? List.of() : List.of(0));

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.enter(CAR, ENTRY_CLOCK)
        );

        assertEquals(ParkingFailure.LOT_FULL, exception.getFailure());
        assertEquals(new SpaceSummary(0, 0, 0), lot.getSpaceSummary());
        assertTrue(lot.getParkingHistory(CAR.getPlateNumber()).isEmpty());
    }

    // 10.6.3 — Exit and fee

    @Test
    void exit_shouldReleaseOnlyTheAssignedSpace() {
        ParkingLot lot = createLot(List.of(1, 2));
        lot.enter(CAR, ENTRY_CLOCK);
        ParkingEntryResult entry = lot.enter(OTHER_CAR, ENTRY_CLOCK);

        ParkingExitResult result = lot.exit(OTHER_CAR, clockAfterMinutes(41));

        assertEquals(41L, result.parkingDurationMin());
        assertEquals(2000L, result.parkingFeeKrw());
        assertEquals(ParkingSpaceState.AVAILABLE,
            lot.getFloorSpaces(entry.floorNumber()).get(entry.spaceNumber() - 1).currentState());
        assertEquals(ParkingSpaceState.OCCUPIED, lot.getFloorSpaces(1).get(0).currentState());
        assertEquals(new SpaceSummary(3, 1, 2), lot.getSpaceSummary());
    }

    @Test
    void exit_shouldRejectExitTimeEarlierThanEntryTime() {
        ParkingLot lot = createLot(List.of(1));
        ParkingEntryResult entry = lot.enter(CAR, ENTRY_CLOCK);
        ParkingSessionSnapshot before = lot.getParkingSession(entry.sessionId());

        assertThrows(IllegalArgumentException.class, () -> lot.exit(CAR, clockAfterMinutes(-10)));

        assertEquals(before, lot.getParkingSession(entry.sessionId()));
        assertEquals(ParkingSpaceState.OCCUPIED, lot.getFloorSpaces(1).get(0).currentState());
        assertEquals(new SpaceSummary(1, 1, 0), lot.getSpaceSummary());

        ParkingExitResult result = lot.exit(CAR, clockAfterMinutes(41));
        assertEquals(41L, result.parkingDurationMin());
        assertEquals(new SpaceSummary(1, 0, 1), lot.getSpaceSummary());
    }

    @ParameterizedTest
    @CsvSource({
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
    void exit_shouldCalculateParkingFee(long minutes, long seconds, long expectedFee) {
        ParkingLot lot = createLot(List.of(1));
        Clock exitClock = Clock.fixed(
            ENTRY_CLOCK.instant().plusSeconds(minutes * 60 + seconds),
            ZoneOffset.UTC
        );
        lot.enter(CAR, ENTRY_CLOCK);

        ParkingExitResult result = lot.exit(CAR, exitClock);

        assertEquals(expectedFee, result.parkingFeeKrw());
    }

    @Test
    void exit_whenPlateHasNoHistory_throwsSessionNotFound() {
        ParkingLot lot = createLot(List.of(1));
        SpaceSummary before = lot.getSpaceSummary();

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.exit(CAR, clockAfterMinutes(60))
        );

        assertEquals(ParkingFailure.SESSION_NOT_FOUND, exception.getFailure());
        assertEquals(before, lot.getSpaceSummary());
    }

    @Test
    void exit_whenAlreadyExited_throwsSessionAlreadyClosed() {
        ParkingLot lot = createLot(List.of(1));
        ParkingEntryResult entry = lot.enter(CAR, ENTRY_CLOCK);
        lot.exit(CAR, clockAfterMinutes(90));
        ParkingSessionSnapshot before = lot.getParkingSession(entry.sessionId());
        SpaceSummary beforeSummary = lot.getSpaceSummary();

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.exit(CAR, clockAfterMinutes(95))
        );

        assertEquals(ParkingFailure.SESSION_ALREADY_CLOSED, exception.getFailure());
        assertEquals(before, lot.getParkingSession(entry.sessionId()));
        assertEquals(beforeSummary, lot.getSpaceSummary());
    }

    // 10.6.4 — Reentry and reuse

    @Test
    void enter_shouldAllowVehicleToReenterAfterExit() {
        ParkingLot lot = createLot(List.of(1));
        ParkingEntryResult first = lot.enter(CAR, ENTRY_CLOCK);
        Clock firstExitClock = clockAfterMinutes(41);
        lot.exit(CAR, firstExitClock);
        ParkingSessionSnapshot firstSession = lot.getParkingSession(first.sessionId());

        ParkingEntryResult second = lot.enter(CAR, clockAfterMinutes(60));

        assertNotEquals(first.sessionId(), second.sessionId());
        assertEquals(firstSession, lot.getParkingSession(first.sessionId()));
        assertNull(lot.getParkingSession(second.sessionId()).exitTime());

        // Exit by plate must close the current session, not the older one.
        Clock secondExitClock = clockAfterMinutes(80);
        ParkingExitResult secondExit = lot.exit(CAR, secondExitClock);

        assertEquals(0L, secondExit.parkingFeeKrw());
        assertEquals(firstSession, lot.getParkingSession(first.sessionId()));
        assertEquals(secondExitClock.instant(), lot.getParkingSession(second.sessionId()).exitTime());
    }

    @Test
    void enter_shouldReuseReleasedSpaceBeforeLaterAvailableSpaces() {
        ParkingLot lot = createLot(List.of(2, 2));
        lot.enter(CAR, ENTRY_CLOCK);
        lot.enter(OTHER_CAR, ENTRY_CLOCK);
        lot.exit(CAR, clockAfterMinutes(10));

        ParkingEntryResult result = lot.enter(new Vehicle("123다4567"), clockAfterMinutes(20));

        assertEquals(1, result.floorNumber());
        assertEquals(1, result.spaceNumber());
        assertEquals(ParkingSpaceState.OCCUPIED, lot.getFloorSpaces(1).get(0).currentState());
    }

    // 10.6.5 — Session and history

    @Test
    void getParkingSession_returnsActiveSession() {
        ParkingLot lot = createLot(List.of(1, 1));
        lot.enter(OTHER_CAR, ENTRY_CLOCK);
        ParkingEntryResult entry = lot.enter(CAR, ENTRY_CLOCK);

        ParkingSessionSnapshot snapshot = lot.getParkingSession(entry.sessionId());

        assertEquals(new ParkingSessionSnapshot(
            entry.sessionId(), CAR.getPlateNumber(), ENTRY_CLOCK.instant(),
            null, null, 2, 1
        ), snapshot);
    }

    @Test
    void getParkingSession_returnsClosedSession() {
        ParkingLot lot = createLot(List.of(1, 1));
        lot.enter(OTHER_CAR, ENTRY_CLOCK);
        ParkingEntryResult entry = lot.enter(CAR, ENTRY_CLOCK);
        Clock exitClock = clockAfterMinutes(95);
        lot.exit(CAR, exitClock);

        ParkingSessionSnapshot snapshot = lot.getParkingSession(entry.sessionId());

        assertEquals(new ParkingSessionSnapshot(
            entry.sessionId(), CAR.getPlateNumber(), ENTRY_CLOCK.instant(),
            exitClock.instant(), 7000L, 2, 1
        ), snapshot);
    }

    @Test
    void getParkingSession_throwsException_whenNotFound() {
        ParkingLot lot = createLot(List.of(1));

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.getParkingSession(999L)
        );

        assertEquals(ParkingFailure.SESSION_NOT_FOUND, exception.getFailure());
    }

    @Test
    void getParkingSession_returnsIndependentSnapshot() {
        ParkingLot lot = createLot(List.of(1));
        ParkingEntryResult entry = lot.enter(CAR, ENTRY_CLOCK);
        ParkingSessionSnapshot before = lot.getParkingSession(entry.sessionId());
        Clock exitClock = clockAfterMinutes(95);

        lot.exit(CAR, exitClock);
        ParkingSessionSnapshot after = lot.getParkingSession(entry.sessionId());

        assertNull(before.exitTime());
        assertNull(before.parkingFeeKrw());
        assertEquals(exitClock.instant(), after.exitTime());
        assertEquals(7000L, after.parkingFeeKrw());
    }

    @Test
    void getParkingHistory_returnsEmptyList_whenNoHistory() {
        ParkingLot lot = createLot(List.of(1));

        assertTrue(lot.getParkingHistory(CAR.getPlateNumber()).isEmpty());
    }

    @Test
    void getParkingHistory_returnsMultipleSessionsForRequestedPlate() {
        ParkingLot lot = createLot(List.of(3));
        ParkingEntryResult first = lot.enter(CAR, ENTRY_CLOCK);
        lot.enter(OTHER_CAR, ENTRY_CLOCK);
        lot.exit(CAR, clockAfterMinutes(95));
        ParkingEntryResult second = lot.enter(CAR, clockAfterMinutes(120));

        List<ParkingSessionSnapshot> history = lot.getParkingHistory(CAR.getPlateNumber());

        assertEquals(List.of(
            lot.getParkingSession(first.sessionId()),
            lot.getParkingSession(second.sessionId())
        ), history);
        assertTrue(history.get(0).entryTime().isBefore(history.get(1).entryTime()));
    }

    @Test
    void getParkingHistory_returnsImmutableIndependentList() {
        ParkingLot lot = createLot(List.of(1));
        lot.enter(CAR, ENTRY_CLOCK);
        List<ParkingSessionSnapshot> before = lot.getParkingHistory(CAR.getPlateNumber());

        assertThrows(UnsupportedOperationException.class, () -> before.remove(0));
        lot.exit(CAR, clockAfterMinutes(10));
        lot.enter(CAR, clockAfterMinutes(20));

        assertEquals(1, before.size());
        assertNull(before.get(0).exitTime());
        assertEquals(2, lot.getParkingHistory(CAR.getPlateNumber()).size());
    }

    // 10.6.6 — Availability

    @Test
    void getSpaceSummaryAndFloorSummaries_reflectEntryAndExit() {
        ParkingLot lot = createLot(List.of(2, 0, 2));
        lot.enter(CAR, ENTRY_CLOCK);
        lot.enter(OTHER_CAR, ENTRY_CLOCK);
        lot.enter(new Vehicle("123다4567"), ENTRY_CLOCK);
        lot.exit(CAR, clockAfterMinutes(10));

        assertEquals(new SpaceSummary(4, 2, 2), lot.getSpaceSummary());
        assertEquals(List.of(
            new FloorSummary(1, new SpaceSummary(2, 1, 1)),
            new FloorSummary(2, new SpaceSummary(0, 0, 0)),
            new FloorSummary(3, new SpaceSummary(2, 1, 1))
        ), lot.getFloorSummaries());
    }

    @Test
    void getFloorSummaries_returnsImmutableIndependentList() {
        ParkingLot lot = createLot(List.of(2));
        List<FloorSummary> before = lot.getFloorSummaries();

        assertThrows(UnsupportedOperationException.class, () -> before.remove(0));
        lot.enter(CAR, ENTRY_CLOCK);

        assertEquals(List.of(new FloorSummary(1, new SpaceSummary(2, 0, 2))), before);
        assertEquals(List.of(new FloorSummary(1, new SpaceSummary(2, 1, 1))),
            lot.getFloorSummaries());
    }

    @Test
    void getFloorSpaces_returnsOrderedSnapshotsForRequestedFloor() {
        ParkingLot lot = createLot(List.of(1, 3));
        lot.enter(OTHER_CAR, ENTRY_CLOCK);
        lot.enter(CAR, ENTRY_CLOCK);

        List<ParkingSpaceSnapshot> spaces = lot.getFloorSpaces(2);

        assertEquals(3, spaces.size());
        for (int i = 0; i < spaces.size(); i++) {
            ParkingSpaceSnapshot space = spaces.get(i);
            assertEquals(2, space.floorNumber());
            assertEquals(i + 1, space.spaceNumber());
            assertEquals(i == 0 ? ParkingSpaceState.OCCUPIED : ParkingSpaceState.AVAILABLE,
                space.currentState());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 2})
    void getFloorSpaces_whenFloorNotFound_throwsException(int floorNumber) {
        ParkingLot lot = createLot(List.of(1));

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> lot.getFloorSpaces(floorNumber)
        );

        assertEquals(ParkingFailure.FLOOR_NOT_FOUND, exception.getFailure());
    }

    @Test
    void getFloorSpaces_returnsImmutableIndependentList() {
        ParkingLot lot = createLot(List.of(1));
        List<ParkingSpaceSnapshot> before = lot.getFloorSpaces(1);

        assertThrows(UnsupportedOperationException.class, () -> before.remove(0));
        lot.enter(CAR, ENTRY_CLOCK);

        assertEquals(1, before.size());
        assertEquals(ParkingSpaceState.AVAILABLE, before.get(0).currentState());
        assertEquals(ParkingSpaceState.OCCUPIED, lot.getFloorSpaces(1).get(0).currentState());
    }

    // 10.6.7 — Concurrency

    @Test
    void concurrentEntry_doesNotExceedCapacity() throws Exception {
        ParkingLot lot = createLot(List.of(1));

        List<EntryAttempt> attempts = runConcurrentEntries(lot, List.of(CAR, OTHER_CAR));

        assertEquals(1L, attempts.stream().filter(a -> a.result() != null).count());
        assertEquals(1L, attempts.stream().filter(a -> a.failure() == ParkingFailure.LOT_FULL).count());
        assertEquals(new SpaceSummary(1, 1, 0), lot.getSpaceSummary());
        assertEquals(1, lot.getParkingHistory(CAR.getPlateNumber()).size()
            + lot.getParkingHistory(OTHER_CAR.getPlateNumber()).size());
    }

    @Test
    void concurrentEntry_generatesUniqueSessionIdsAndAllocatesDistinctSpaces() throws Exception {
        int vehicleCount = 10;
        ParkingLot lot = createLot(List.of(6, 6));
        List<Vehicle> cars = new ArrayList<>();
        for (int i = 0; i < vehicleCount; i++) {
            cars.add(new Vehicle(String.format(Locale.ROOT, "123가%04d", 1000 + i)));
        }

        List<EntryAttempt> attempts = runConcurrentEntries(lot, cars);
        Set<Long> sessionIds = new HashSet<>();
        Set<SpaceLocation> locations = new HashSet<>();

        for (int i = 0; i < attempts.size(); i++) {
            EntryAttempt attempt = attempts.get(i);
            assertNull(attempt.failure());
            ParkingEntryResult result = attempt.result();
            assertNotNull(result, "Entry must succeed");
            assertTrue(result.sessionId() > 0);
            assertTrue(sessionIds.add(result.sessionId()), "Duplicate session ID: " + result.sessionId());

            ParkingSessionSnapshot snapshot = lot.getParkingSession(result.sessionId());
            assertEquals(cars.get(i).getPlateNumber(), snapshot.plateNumber());
            assertNull(snapshot.exitTime());
            assertNull(snapshot.parkingFeeKrw());
            assertEquals(result.floorNumber(), snapshot.floorNumber());
            assertEquals(result.spaceNumber(), snapshot.spaceNumber());
            assertTrue(locations.add(new SpaceLocation(snapshot.floorNumber(), snapshot.spaceNumber())),
                "Duplicate assigned space: " + snapshot.floorNumber() + "/" + snapshot.spaceNumber());
            assertEquals(ParkingSpaceState.OCCUPIED,
                lot.getFloorSpaces(snapshot.floorNumber()).get(snapshot.spaceNumber() - 1).currentState());
        }

        assertEquals(vehicleCount, sessionIds.size());
        assertEquals(vehicleCount, locations.size());
        assertEquals(new SpaceSummary(12, 10, 2), lot.getSpaceSummary());
    }

    @Test
    void concurrentEntry_forSamePlateCreatesOnlyOneActiveSession() throws Exception {
        ParkingLot lot = createLot(List.of(2));
        Vehicle samePlate = new Vehicle(CAR.getPlateNumber());

        List<EntryAttempt> attempts = runConcurrentEntries(lot, List.of(CAR, samePlate));

        assertEquals(1L, attempts.stream().filter(a -> a.result() != null).count());
        assertEquals(1L, attempts.stream()
            .filter(a -> a.failure() == ParkingFailure.VEHICLE_ALREADY_PARKED).count());
        List<ParkingSessionSnapshot> history = lot.getParkingHistory(CAR.getPlateNumber());
        assertEquals(1, history.size());
        assertNull(history.get(0).exitTime());
        assertEquals(new SpaceSummary(2, 1, 1), lot.getSpaceSummary());
    }

    // Keep the concurrency setup shared; assertions remain in each test.
    private List<EntryAttempt> runConcurrentEntries(ParkingLot lot, List<Vehicle> cars)
            throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(cars.size());
        CountDownLatch readyGate = new CountDownLatch(cars.size());
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<ParkingEntryResult>> futures = new ArrayList<>();

        try {
            for (Vehicle car : cars) {
                futures.add(executor.submit(() -> {
                    readyGate.countDown();
                    startGate.await();
                    return lot.enter(car, ENTRY_CLOCK);
                }));
            }

            assertTrue(readyGate.await(5, TimeUnit.SECONDS), "Workers did not become ready");
            startGate.countDown();

            List<EntryAttempt> attempts = new ArrayList<>();
            for (Future<ParkingEntryResult> future : futures) {
                try {
                    attempts.add(new EntryAttempt(future.get(5, TimeUnit.SECONDS), null));
                } catch (ExecutionException e) {
                    ParkingException exception = assertInstanceOf(ParkingException.class, e.getCause());
                    attempts.add(new EntryAttempt(null, exception.getFailure()));
                }
            }
            return attempts;
        } finally {
            startGate.countDown();
            executor.shutdownNow();
        }
    }

    private record EntryAttempt(ParkingEntryResult result, ParkingFailure failure) {}
    private record SpaceLocation(int floorNumber, int spaceNumber) {}
}