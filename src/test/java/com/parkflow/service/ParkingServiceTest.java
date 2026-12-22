package com.parkflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageRequest;

import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.persistence.entity.ParkingFloorEntity;
import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.entity.ParkingSessionEntity;
import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.entity.id.ParkingFloorId;
import com.parkflow.persistence.entity.id.ParkingSessionId;
import com.parkflow.persistence.repository.FloorSpaceCount;
import com.parkflow.persistence.repository.ParkingFloorRepository;
import com.parkflow.persistence.repository.ParkingLotRepository;
import com.parkflow.persistence.repository.ParkingSessionRepository;
import com.parkflow.persistence.repository.ParkingSpaceRepository;

import jakarta.persistence.EntityManager;

class ParkingServiceTest {
    private static final int LOT_ID = 1;
    private static final int UNKNOWN_LOT_ID = 999;
    private static final String PLATE_NUMBER = "123가4567";
    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC
    );

    private final ParkingLotRepository parkingLotRepo = mock(ParkingLotRepository.class);
    private final ParkingFloorRepository parkingFloorRepo = mock(ParkingFloorRepository.class);
    private final ParkingSpaceRepository parkingSpaceRepo = mock(ParkingSpaceRepository.class);
    private final ParkingSessionRepository parkingSessionRepo = mock(ParkingSessionRepository.class);
    private final EntityManager entityManager = mock(EntityManager.class);

    private final ParkingService service = new ParkingService(
        CLOCK, parkingLotRepo, parkingFloorRepo,
        parkingSpaceRepo, parkingSessionRepo, entityManager
    );

    // Test fixtures

    private ParkingSpaceEntity createSpace(ParkingLotEntity lot, int floor, int id, int number) {
        return new ParkingSpaceEntity(new ParkingFloorEntity(lot, floor), id, number);
    }

    private ParkingSessionEntity createSession(ParkingLotEntity lot, long id, Instant entryTime) {
        return new ParkingSessionEntity(createSpace(lot, 2, 18, 3), id, PLATE_NUMBER, entryTime);
    }

    private ParkingLotEntity stubReadableLot(int lotId) {
        ParkingLotEntity lot = new ParkingLotEntity(lotId);
        when(parkingLotRepo.findById(lotId)).thenReturn(Optional.of(lot));
        return lot;
    }

    private ParkingLotEntity stubLockedLot(int lotId) {
        ParkingLotEntity lot = new ParkingLotEntity(lotId);
        when(parkingLotRepo.findByIdForUpdate(lotId)).thenReturn(Optional.of(lot));
        return lot;
    }

    private void stubActiveSession(int lotId, Optional<ParkingSessionEntity> session) {
        when(parkingSessionRepo.findById_LotIdAndPlateNumberAndExitTimeIsNull(lotId, PLATE_NUMBER))
            .thenReturn(session);
    }

    private void stubAvailableSpaces(int lotId, List<ParkingSpaceEntity> spaces) {
        when(parkingSpaceRepo.findAvailableSpacesByLotId(lotId, PageRequest.of(0, 1)))
            .thenReturn(spaces);
    }

    private FloorSpaceCount floorCount(int floorNumber, long count) {
        FloorSpaceCount projection = mock(FloorSpaceCount.class);
        when(projection.getFloorNumber()).thenReturn(floorNumber);
        when(projection.getSpaceCount()).thenReturn(count);
        return projection;
    }

    // Supports either int or long count signatures during the migration.
    private static Number countValue(Class<?> returnType, int count) {
        if (returnType == int.class || returnType == Integer.class) {
            return Integer.valueOf(count);
        }
        return Long.valueOf(count);
    }

    // Vehicle entry

    @Test
    void enterVehicle_persistsSessionAndReturnsResult() {
        ParkingLotEntity lot = stubLockedLot(LOT_ID);
        ParkingSpaceEntity space = createSpace(lot, 2, 18, 3);
        stubActiveSession(LOT_ID, Optional.empty());
        stubAvailableSpaces(LOT_ID, List.of(space));

        assertEquals(new ParkingEntryResult(1L, 2, 3), service.enterVehicle(LOT_ID, PLATE_NUMBER));
        assertEquals(2L, lot.getNextSessionId());

        ArgumentCaptor<ParkingSessionEntity> captor = ArgumentCaptor.forClass(ParkingSessionEntity.class);
        InOrder order = inOrder(parkingLotRepo, parkingSessionRepo, parkingSpaceRepo, entityManager);
        order.verify(parkingLotRepo).findByIdForUpdate(LOT_ID);
        order.verify(parkingSessionRepo).findById_LotIdAndPlateNumberAndExitTimeIsNull(LOT_ID, PLATE_NUMBER);
        order.verify(parkingSpaceRepo).findAvailableSpacesByLotId(LOT_ID, PageRequest.of(0, 1));
        order.verify(entityManager).persist(captor.capture());

        ParkingSessionEntity saved = captor.getValue();
        assertEquals(LOT_ID, saved.getId().getLotId());
        assertEquals(1L, saved.getId().getSessionId());
        assertEquals(18, saved.getSpaceId());
        assertEquals(PLATE_NUMBER, saved.getPlateNumber());
        assertEquals(CLOCK.instant(), saved.getEntryTime());
        assertNull(saved.getExitTime());
        assertNull(saved.getParkingFeeKrw());
        assertSame(space, saved.getParkingSpace());
    }

    @Test
    void enterVehicle_whenLotNotFound_throwsException() {
        when(parkingLotRepo.findByIdForUpdate(UNKNOWN_LOT_ID)).thenReturn(Optional.empty());
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.enterVehicle(UNKNOWN_LOT_ID, PLATE_NUMBER));
        assertEquals(ParkingFailure.LOT_NOT_FOUND, ex.getFailure());
        verifyNoInteractions(parkingFloorRepo, parkingSpaceRepo, parkingSessionRepo, entityManager);
    }

    @Test
    void enterVehicle_whenVehicleAlreadyParked_throwsException() {
        ParkingLotEntity lot = stubLockedLot(LOT_ID);
        stubActiveSession(LOT_ID, Optional.of(createSession(lot, 42L, CLOCK.instant())));
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.enterVehicle(LOT_ID, PLATE_NUMBER));
        assertEquals(ParkingFailure.VEHICLE_ALREADY_PARKED, ex.getFailure());
        assertEquals(1L, lot.getNextSessionId());
        verifyNoInteractions(parkingSpaceRepo, entityManager);
    }

    @Test
    void enterVehicle_whenLotFull_throwsException() {
        ParkingLotEntity lot = stubLockedLot(LOT_ID);
        stubActiveSession(LOT_ID, Optional.empty());
        stubAvailableSpaces(LOT_ID, List.of());
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.enterVehicle(LOT_ID, PLATE_NUMBER));
        assertEquals(ParkingFailure.LOT_FULL, ex.getFailure());
        assertEquals(1L, lot.getNextSessionId());
        verifyNoInteractions(entityManager);
    }

    @Test
    void enterVehicle_usesRequestedLotOnly() {
        int otherLotId = 2;
        ParkingLotEntity lot = stubLockedLot(otherLotId);
        stubActiveSession(otherLotId, Optional.empty());
        stubAvailableSpaces(otherLotId, List.of(createSpace(lot, 1, 4, 4)));
        assertEquals(new ParkingEntryResult(1L, 1, 4), service.enterVehicle(otherLotId, PLATE_NUMBER));
        verify(parkingLotRepo).findByIdForUpdate(otherLotId);
        verify(parkingSessionRepo).findById_LotIdAndPlateNumberAndExitTimeIsNull(otherLotId, PLATE_NUMBER);
        verify(parkingSpaceRepo).findAvailableSpacesByLotId(otherLotId, PageRequest.of(0, 1));
        ArgumentCaptor<ParkingSessionEntity> captor = ArgumentCaptor.forClass(ParkingSessionEntity.class);
        verify(entityManager).persist(captor.capture());
        assertEquals(otherLotId, captor.getValue().getId().getLotId());
        verifyNoMoreInteractions(parkingLotRepo, parkingSessionRepo, parkingSpaceRepo);
    }

    // Vehicle exit

    @Test
    void exitVehicle_completesSessionAndReturnsResult() {
        ParkingLotEntity lot = stubLockedLot(LOT_ID);
        Instant entryTime = CLOCK.instant().minusSeconds(95 * 60L);
        ParkingSessionEntity active = createSession(lot, 42L, entryTime);
        stubActiveSession(LOT_ID, Optional.of(active));

        assertEquals(new ParkingExitResult(95L, 7000L), service.exitVehicle(LOT_ID, PLATE_NUMBER));
        assertEquals(CLOCK.instant(), active.getExitTime());
        assertEquals(Integer.valueOf(7000), active.getParkingFeeKrw());
        assertEquals(42L, active.getId().getSessionId());
        assertEquals(entryTime, active.getEntryTime());
        assertEquals(PLATE_NUMBER, active.getPlateNumber());
        assertEquals(18, active.getSpaceId());

        InOrder order = inOrder(parkingLotRepo, parkingSessionRepo);
        order.verify(parkingLotRepo).findByIdForUpdate(LOT_ID);
        order.verify(parkingSessionRepo).findById_LotIdAndPlateNumberAndExitTimeIsNull(LOT_ID, PLATE_NUMBER);
        verifyNoMoreInteractions(parkingSessionRepo);
        verifyNoInteractions(parkingSpaceRepo, entityManager);
    }

    @Test
    void exitVehicle_whenLotNotFound_throwsException() {
        when(parkingLotRepo.findByIdForUpdate(UNKNOWN_LOT_ID)).thenReturn(Optional.empty());
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.exitVehicle(UNKNOWN_LOT_ID, PLATE_NUMBER));
        assertEquals(ParkingFailure.LOT_NOT_FOUND, ex.getFailure());
        verifyNoInteractions(parkingFloorRepo, parkingSpaceRepo, parkingSessionRepo, entityManager);
    }

    @Test
    void exitVehicle_whenSessionNotFound_throwsException() {
        stubLockedLot(LOT_ID);
        stubActiveSession(LOT_ID, Optional.empty());
        when(parkingSessionRepo.existsById_LotIdAndPlateNumber(LOT_ID, PLATE_NUMBER)).thenReturn(false);
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.exitVehicle(LOT_ID, PLATE_NUMBER));
        assertEquals(ParkingFailure.SESSION_NOT_FOUND, ex.getFailure());
        verify(parkingSessionRepo).existsById_LotIdAndPlateNumber(LOT_ID, PLATE_NUMBER);
        verifyNoInteractions(parkingSpaceRepo, entityManager);
    }

    @Test
    void exitVehicle_whenSessionAlreadyClosed_throwsException() {
        stubLockedLot(LOT_ID);
        stubActiveSession(LOT_ID, Optional.empty());
        when(parkingSessionRepo.existsById_LotIdAndPlateNumber(LOT_ID, PLATE_NUMBER)).thenReturn(true);
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.exitVehicle(LOT_ID, PLATE_NUMBER));
        assertEquals(ParkingFailure.SESSION_ALREADY_CLOSED, ex.getFailure());
        verify(parkingSessionRepo).existsById_LotIdAndPlateNumber(LOT_ID, PLATE_NUMBER);
        verifyNoInteractions(parkingSpaceRepo, entityManager);
    }

    @Test
    void exitVehicle_whenExitTimeIsBeforeEntryTime_preservesSession() {
        ParkingLotEntity lot = stubLockedLot(LOT_ID);
        Instant entryTime = CLOCK.instant().plusSeconds(60);
        ParkingSessionEntity active = createSession(lot, 42L, entryTime);
        stubActiveSession(LOT_ID, Optional.of(active));
        assertThrows(IllegalArgumentException.class, () -> service.exitVehicle(LOT_ID, PLATE_NUMBER));
        assertNull(active.getExitTime());
        assertNull(active.getParkingFeeKrw());
        assertEquals(entryTime, active.getEntryTime());
        verifyNoInteractions(parkingSpaceRepo, entityManager);
    }

    // Session and history queries

    @Test
    void getParkingSession_returnsActiveSnapshotUsingCompositeId() {
        int otherLotId = 2;
        ParkingLotEntity lot = stubReadableLot(otherLotId);
        ParkingSessionEntity session = createSession(lot, 42L, CLOCK.instant());
        ParkingSessionId id = new ParkingSessionId(otherLotId, 42L);
        when(parkingSessionRepo.findById(id)).thenReturn(Optional.of(session));

        ParkingSessionSnapshot expected = new ParkingSessionSnapshot(
            42L, PLATE_NUMBER, CLOCK.instant(), null, null, 2, 3
        );
        assertEquals(expected, service.getParkingSession(otherLotId, 42L));
        verify(parkingLotRepo).findById(otherLotId);
        verify(parkingSessionRepo).findById(id);
        verifyNoMoreInteractions(parkingLotRepo, parkingSessionRepo);
        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @CsvSource({"20, 0", "95, 7000"})
    void getParkingSession_returnsClosedSnapshotIncludingZeroFee(long minutes, long fee) {
        ParkingLotEntity lot = stubReadableLot(LOT_ID);
        Instant entryTime = CLOCK.instant().minusSeconds(minutes * 60);
        ParkingSessionEntity session = createSession(lot, 42L, entryTime);
        session.applyExit(CLOCK.instant(), fee);
        when(parkingSessionRepo.findById(new ParkingSessionId(LOT_ID, 42L)))
            .thenReturn(Optional.of(session));

        assertEquals(new ParkingSessionSnapshot(42L, PLATE_NUMBER, entryTime,
            CLOCK.instant(), fee, 2, 3), service.getParkingSession(LOT_ID, 42L));
    }

    @Test
    void getParkingSession_whenSessionNotFound_throwsException() {
        stubReadableLot(LOT_ID);
        when(parkingSessionRepo.findById(new ParkingSessionId(LOT_ID, 999L)))
            .thenReturn(Optional.empty());
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.getParkingSession(LOT_ID, 999L));
        assertEquals(ParkingFailure.SESSION_NOT_FOUND, ex.getFailure());
    }

    @Test
    void getParkingHistory_preservesRepositoryOrderAndMapsSnapshots() {
        ParkingLotEntity lot = stubReadableLot(LOT_ID);
        Instant oldEntry = CLOCK.instant().minusSeconds(7200);
        Instant oldExit = CLOCK.instant().minusSeconds(3600);
        ParkingSessionEntity older = createSession(lot, 41L, oldEntry);
        older.applyExit(oldExit, 3000L);
        ParkingSessionEntity newer = createSession(lot, 42L, CLOCK.instant());
        when(parkingSessionRepo.findById_LotIdAndPlateNumberOrderByEntryTimeDescId_SessionIdDesc(
            LOT_ID, PLATE_NUMBER)).thenReturn(List.of(newer, older));

        List<ParkingSessionSnapshot> expected = List.of(
            new ParkingSessionSnapshot(42L, PLATE_NUMBER, CLOCK.instant(), null, null, 2, 3),
            new ParkingSessionSnapshot(41L, PLATE_NUMBER, oldEntry, oldExit, 3000L, 2, 3)
        );
        List<ParkingSessionSnapshot> actual = service.getParkingHistory(LOT_ID, PLATE_NUMBER);
        assertEquals(expected, actual);
        assertThrows(UnsupportedOperationException.class, () -> actual.add(expected.getFirst()));
        verify(parkingSessionRepo).findById_LotIdAndPlateNumberOrderByEntryTimeDescId_SessionIdDesc(
            LOT_ID, PLATE_NUMBER);
    }

    @Test
    void getParkingHistory_whenNoSessions_returnsEmptyList() {
        stubReadableLot(LOT_ID);
        when(parkingSessionRepo.findById_LotIdAndPlateNumberOrderByEntryTimeDescId_SessionIdDesc(
            LOT_ID, PLATE_NUMBER)).thenReturn(List.of());
        assertEquals(List.of(), service.getParkingHistory(LOT_ID, PLATE_NUMBER));
    }

    // Lot summary

    @ParameterizedTest
    @CsvSource({"0, 0", "45, 0", "45, 12", "45, 45"})
    void getSpaceSummary_returnsCorrectCounts(int total, int occupied) {
        stubReadableLot(LOT_ID);
        when(parkingSpaceRepo.countById_LotId(LOT_ID))
            .thenAnswer(inv -> countValue(inv.getMethod().getReturnType(), total));
        when(parkingSessionRepo.countById_LotIdAndExitTimeIsNull(LOT_ID))
            .thenAnswer(inv -> countValue(inv.getMethod().getReturnType(), occupied));
        assertEquals(new SpaceSummary(total, occupied, total - occupied), service.getSpaceSummary(LOT_ID));
        verify(parkingSpaceRepo).countById_LotId(LOT_ID);
        verify(parkingSessionRepo).countById_LotIdAndExitTimeIsNull(LOT_ID);
        verifyNoInteractions(parkingFloorRepo, entityManager);
    }

    // Floor summaries

    @Test
    void getFloorSummaries_handlesNonConsecutiveAndEmptyFloors() {
        ParkingLotEntity lot = stubReadableLot(LOT_ID);
        when(parkingFloorRepo.findById_LotIdOrderById_FloorNumberAsc(LOT_ID))
            .thenReturn(List.of(new ParkingFloorEntity(lot, 1),
                new ParkingFloorEntity(lot, 3), new ParkingFloorEntity(lot, 5)));
        // Aggregate order need not match floor order.
        List<FloorSpaceCount> totals = List.of(floorCount(3, 15), floorCount(1, 15));
        List<FloorSpaceCount> occupied = List.of(floorCount(1, 10));
        when(parkingSpaceRepo.countSpacesByFloor(LOT_ID)).thenReturn(totals);
        when(parkingSessionRepo.countOccupiedSpacesByFloor(LOT_ID)).thenReturn(occupied);

        List<FloorSummary> expected = List.of(
            new FloorSummary(1, new SpaceSummary(15, 10, 5)),
            new FloorSummary(3, new SpaceSummary(15, 0, 15)),
            new FloorSummary(5, new SpaceSummary(0, 0, 0))
        );
        List<FloorSummary> actual = service.getFloorSummaries(LOT_ID);
        assertEquals(expected, actual);
        assertThrows(UnsupportedOperationException.class, () -> actual.add(expected.getFirst()));
        verify(parkingFloorRepo).findById_LotIdOrderById_FloorNumberAsc(LOT_ID);
        verify(parkingSpaceRepo).countSpacesByFloor(LOT_ID);
        verify(parkingSessionRepo).countOccupiedSpacesByFloor(LOT_ID);
        verifyNoMoreInteractions(parkingFloorRepo, parkingSpaceRepo, parkingSessionRepo);
    }

    @Test
    void getFloorSummaries_whenNoFloors_returnsEmptyList() {
        stubReadableLot(LOT_ID);
        when(parkingFloorRepo.findById_LotIdOrderById_FloorNumberAsc(LOT_ID)).thenReturn(List.of());
        when(parkingSpaceRepo.countSpacesByFloor(LOT_ID)).thenReturn(List.of());
        when(parkingSessionRepo.countOccupiedSpacesByFloor(LOT_ID)).thenReturn(List.of());
        assertEquals(List.of(), service.getFloorSummaries(LOT_ID));
    }

    // Individual floor spaces

    @Test
    void getFloorSpaces_mapsOccupiedIdsAndPreservesSpaceNumberOrder() {
        ParkingLotEntity lot = stubReadableLot(LOT_ID);
        int floorNumber = 3;
        ParkingFloorId floorId = new ParkingFloorId(LOT_ID, floorNumber);
        when(parkingFloorRepo.existsById(floorId)).thenReturn(true);
        // IDs deliberately differ from space numbers.
        when(parkingSpaceRepo.findById_LotIdAndFloorNumberOrderBySpaceNumberAsc(LOT_ID, floorNumber))
            .thenReturn(List.of(createSpace(lot, floorNumber, 31, 1),
                createSpace(lot, floorNumber, 35, 2), createSpace(lot, floorNumber, 32, 3)));
        when(parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, floorNumber))
            .thenReturn(Set.of(31, 32));

        List<ParkingSpaceSnapshot> expected = List.of(
            new ParkingSpaceSnapshot(31, floorNumber, 1, ParkingSpaceState.OCCUPIED),
            new ParkingSpaceSnapshot(35, floorNumber, 2, ParkingSpaceState.AVAILABLE),
            new ParkingSpaceSnapshot(32, floorNumber, 3, ParkingSpaceState.OCCUPIED)
        );
        List<ParkingSpaceSnapshot> actual = service.getFloorSpaces(LOT_ID, floorNumber);
        assertEquals(expected, actual);
        assertThrows(UnsupportedOperationException.class, () -> actual.add(expected.getFirst()));
        verify(parkingFloorRepo).existsById(floorId);
        verify(parkingSpaceRepo).findById_LotIdAndFloorNumberOrderBySpaceNumberAsc(LOT_ID, floorNumber);
        verify(parkingSessionRepo).findOccupiedSpaceIdsByFloor(LOT_ID, floorNumber);
        verifyNoMoreInteractions(parkingFloorRepo, parkingSpaceRepo, parkingSessionRepo);
        verifyNoInteractions(entityManager);
    }

    @Test
    void getFloorSpaces_whenFloorNotFound_throwsException() {
        stubReadableLot(LOT_ID);
        when(parkingFloorRepo.existsById(new ParkingFloorId(LOT_ID, 99))).thenReturn(false);
        ParkingException ex = assertThrows(ParkingException.class,
            () -> service.getFloorSpaces(LOT_ID, 99));
        assertEquals(ParkingFailure.FLOOR_NOT_FOUND, ex.getFailure());
        verifyNoInteractions(parkingSpaceRepo, parkingSessionRepo, entityManager);
    }

    @Test
    void getFloorSpaces_whenFloorHasNoSpaces_returnsEmptyList() {
        stubReadableLot(LOT_ID);
        int floorNumber = 5;
        when(parkingFloorRepo.existsById(new ParkingFloorId(LOT_ID, floorNumber))).thenReturn(true);
        when(parkingSpaceRepo.findById_LotIdAndFloorNumberOrderBySpaceNumberAsc(LOT_ID, floorNumber))
            .thenReturn(List.of());
        when(parkingSessionRepo.findOccupiedSpaceIdsByFloor(LOT_ID, floorNumber)).thenReturn(Set.of());
        assertEquals(List.of(), service.getFloorSpaces(LOT_ID, floorNumber));
    }

    // Missing lot validation for every read operation

    @ParameterizedTest
    @ValueSource(strings = {"session", "history", "summary", "floors", "spaces"})
    void readOperation_whenLotNotFound_throwsException(String operation) {
        when(parkingLotRepo.findById(UNKNOWN_LOT_ID)).thenReturn(Optional.empty());
        ParkingException ex = assertThrows(ParkingException.class, () -> {
            switch (operation) {
                case "session" -> service.getParkingSession(UNKNOWN_LOT_ID, 42L);
                case "history" -> service.getParkingHistory(UNKNOWN_LOT_ID, PLATE_NUMBER);
                case "summary" -> service.getSpaceSummary(UNKNOWN_LOT_ID);
                case "floors" -> service.getFloorSummaries(UNKNOWN_LOT_ID);
                case "spaces" -> service.getFloorSpaces(UNKNOWN_LOT_ID, 1);
                default -> throw new AssertionError("Unknown operation: " + operation);
            }
        });
        assertEquals(ParkingFailure.LOT_NOT_FOUND, ex.getFailure());
        verify(parkingLotRepo).findById(UNKNOWN_LOT_ID);
        verifyNoInteractions(parkingFloorRepo, parkingSpaceRepo, parkingSessionRepo, entityManager);
    }
}
