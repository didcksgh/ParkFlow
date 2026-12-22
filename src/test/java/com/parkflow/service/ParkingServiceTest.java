
package com.parkflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;

import jakarta.persistence.EntityManager;

import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;
import com.parkflow.domain.SpaceSummary;

import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.entity.ParkingFloorEntity;
import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.entity.ParkingSessionEntity;

import com.parkflow.persistence.repository.ParkingLotRepository;
import com.parkflow.persistence.repository.ParkingFloorRepository;
import com.parkflow.persistence.repository.ParkingSpaceRepository;
import com.parkflow.persistence.repository.ParkingSessionRepository;

class ParkingServiceTest {

    private static final int LOT_ID = 1;
    private static final int UNKNOWN_LOT_ID = 999;
    private static final String PLATE_NUMBER = "123가4567";

    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-11-05T10:00:00Z"),
        ZoneOffset.UTC
    );

    private final ParkingLot lot =
        mock(ParkingLot.class);

    private final ParkingLotRepository parkingLotRepo =
        mock(ParkingLotRepository.class);

    private final ParkingFloorRepository parkingFloorRepo =
        mock(ParkingFloorRepository.class);

    private final ParkingSpaceRepository parkingSpaceRepo =
        mock(ParkingSpaceRepository.class);

    private final ParkingSessionRepository parkingSessionRepo =
        mock(ParkingSessionRepository.class);

    private final EntityManager entityManager =
        mock(EntityManager.class);

    private final ParkingService service = new ParkingService(
        CLOCK,
        Map.of(LOT_ID, lot),
        parkingLotRepo,
        parkingFloorRepo,
        parkingSpaceRepo,
        parkingSessionRepo,
        entityManager
    );

    // Test fixtures

    private ParkingSpaceEntity createSpace(
        ParkingLotEntity lotEntity,
        int floorNumber,
        int spaceId,
        int spaceNumber
    ) {
        ParkingFloorEntity floorEntity =
            new ParkingFloorEntity(lotEntity, floorNumber);

        return new ParkingSpaceEntity(
            floorEntity,
            spaceId,
            spaceNumber
        );
    }

    private ParkingSessionEntity createActiveSession(
        ParkingLotEntity lotEntity,
        Instant entryTime
    ) {
        ParkingSpaceEntity spaceEntity =
            createSpace(lotEntity, 2, 18, 3);

        return new ParkingSessionEntity(
            spaceEntity,
            42L,
            PLATE_NUMBER,
            entryTime
        );
    }

    // ==================================================
    // Vehicle Entry Tests
    // ==================================================

    @Test
    void enterVehicle_persistsSessionAndReturnsResult() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        ParkingSpaceEntity spaceEntity =
            createSpace(lotEntity, 2, 18, 3);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.empty());

        when(parkingSpaceRepo.findAvailableSpacesByLotId(
            LOT_ID, PageRequest.of(0, 1)
        )).thenReturn(List.of(spaceEntity));

        ParkingEntryResult actual =
            service.enterVehicle(LOT_ID, PLATE_NUMBER);

        assertEquals(
            new ParkingEntryResult(1L, 2, 3),
            actual
        );

        assertEquals(2L, lotEntity.getNextSessionId());

        ArgumentCaptor<ParkingSessionEntity> captor =
            ArgumentCaptor.forClass(ParkingSessionEntity.class);

        verify(entityManager).persist(captor.capture());

        ParkingSessionEntity savedSession = captor.getValue();

        assertEquals(LOT_ID, savedSession.getId().getLotId());
        assertEquals(1L, savedSession.getId().getSessionId());
        assertEquals(18, savedSession.getSpaceId());
        assertEquals(PLATE_NUMBER, savedSession.getPlateNumber());
        assertEquals(CLOCK.instant(), savedSession.getEntryTime());

        assertNull(savedSession.getExitTime());
        assertNull(savedSession.getParkingFeeKrw());

        assertSame(spaceEntity, savedSession.getParkingSpace());

        verifyNoInteractions(lot);
    }

    @Test
    void enterVehicle_whenLotNotFound_throwsException() {

        when(parkingLotRepo.findByIdForUpdate(UNKNOWN_LOT_ID))
            .thenReturn(Optional.empty());

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.enterVehicle(
                UNKNOWN_LOT_ID, PLATE_NUMBER
            )
        );

        assertEquals(
            ParkingFailure.LOT_NOT_FOUND,
            exception.getFailure()
        );

        verifyNoInteractions(
            lot,
            parkingSessionRepo,
            parkingSpaceRepo,
            entityManager
        );
    }

    @Test
    void enterVehicle_whenVehicleAlreadyParked_throwsException() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        ParkingSessionEntity activeSession =
            mock(ParkingSessionEntity.class);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.of(activeSession));

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.enterVehicle(LOT_ID, PLATE_NUMBER)
        );

        assertEquals(
            ParkingFailure.VEHICLE_ALREADY_PARKED,
            exception.getFailure()
        );

        assertEquals(1L, lotEntity.getNextSessionId());

        verifyNoInteractions(
            lot,
            parkingSpaceRepo,
            entityManager
        );
    }

    @Test
    void enterVehicle_whenLotFull_throwsException() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.empty());

        when(parkingSpaceRepo.findAvailableSpacesByLotId(
            LOT_ID, PageRequest.of(0, 1)
        )).thenReturn(List.of());

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.enterVehicle(LOT_ID, PLATE_NUMBER)
        );

        assertEquals(
            ParkingFailure.LOT_FULL,
            exception.getFailure()
        );

        assertEquals(1L, lotEntity.getNextSessionId());

        verifyNoInteractions(lot, entityManager);
    }

    @Test
    void enterVehicle_usesRequestedLotOnly() {

        int otherLotId = 2;

        ParkingLotEntity otherLotEntity =
            new ParkingLotEntity(otherLotId);

        ParkingSpaceEntity spaceEntity =
            createSpace(otherLotEntity, 1, 4, 4);

        when(parkingLotRepo.findByIdForUpdate(otherLotId))
            .thenReturn(Optional.of(otherLotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                otherLotId, PLATE_NUMBER
            ))
            .thenReturn(Optional.empty());

        when(parkingSpaceRepo.findAvailableSpacesByLotId(
            otherLotId, PageRequest.of(0, 1)
        )).thenReturn(List.of(spaceEntity));

        ParkingEntryResult actual =
            service.enterVehicle(otherLotId, PLATE_NUMBER);

        assertEquals(
            new ParkingEntryResult(1L, 1, 4),
            actual
        );

        verify(parkingLotRepo).findByIdForUpdate(otherLotId);

        verify(parkingSessionRepo)
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                otherLotId, PLATE_NUMBER
            );

        verify(parkingSpaceRepo).findAvailableSpacesByLotId(
            otherLotId, PageRequest.of(0, 1)
        );

        ArgumentCaptor<ParkingSessionEntity> captor =
            ArgumentCaptor.forClass(ParkingSessionEntity.class);

        verify(entityManager).persist(captor.capture());

        assertEquals(
            otherLotId,
            captor.getValue().getId().getLotId()
        );

        verifyNoInteractions(lot);

        verifyNoMoreInteractions(
            parkingLotRepo,
            parkingSessionRepo,
            parkingSpaceRepo
        );
    }

    // ==================================================
    // Vehicle Exit Tests
    // ==================================================

    @Test
    void exitVehicle_completesSessionAndReturnsResult() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        Instant entryTime = CLOCK.instant()
            .minus(95, ChronoUnit.MINUTES);

        ParkingSessionEntity activeSession =
            createActiveSession(lotEntity, entryTime);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.of(activeSession));

        ParkingExitResult actual =
            service.exitVehicle(LOT_ID, PLATE_NUMBER);

        assertEquals(
            new ParkingExitResult(95L, 7000L),
            actual
        );

        // Verify the updated session state
        assertEquals(
            CLOCK.instant(),
            activeSession.getExitTime()
        );

        assertEquals(
            Integer.valueOf(7000),
            activeSession.getParkingFeeKrw()
        );

        // Verify unchanged session information
        assertEquals(
            42L,
            activeSession.getId().getSessionId()
        );

        assertEquals(
            entryTime,
            activeSession.getEntryTime()
        );

        assertEquals(
            PLATE_NUMBER,
            activeSession.getPlateNumber()
        );

        assertEquals(18, activeSession.getSpaceId());

        verify(parkingLotRepo).findByIdForUpdate(LOT_ID);

        verify(parkingSessionRepo)
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            );

        // No additional history lookup or explicit save
        verifyNoMoreInteractions(parkingSessionRepo);

        verifyNoInteractions(
            lot,
            parkingSpaceRepo,
            entityManager
        );
    }

    @Test
    void exitVehicle_whenLotNotFound_throwsException() {

        when(parkingLotRepo.findByIdForUpdate(UNKNOWN_LOT_ID))
            .thenReturn(Optional.empty());

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(
                UNKNOWN_LOT_ID, PLATE_NUMBER
            )
        );

        assertEquals(
            ParkingFailure.LOT_NOT_FOUND,
            exception.getFailure()
        );

        verifyNoInteractions(
            lot,
            parkingSessionRepo,
            parkingSpaceRepo,
            entityManager
        );
    }

    @Test
    void exitVehicle_whenSessionNotFound_throwsException() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.empty());

        when(parkingSessionRepo
            .existsById_LotIdAndPlateNumber(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(false);

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(LOT_ID, PLATE_NUMBER)
        );

        assertEquals(
            ParkingFailure.SESSION_NOT_FOUND,
            exception.getFailure()
        );

        verify(parkingSessionRepo)
            .existsById_LotIdAndPlateNumber(
                LOT_ID, PLATE_NUMBER
            );

        verifyNoInteractions(
            lot,
            parkingSpaceRepo,
            entityManager
        );
    }

    @Test
    void exitVehicle_whenSessionAlreadyClosed_throwsException() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.empty());

        when(parkingSessionRepo
            .existsById_LotIdAndPlateNumber(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(true);

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.exitVehicle(LOT_ID, PLATE_NUMBER)
        );

        assertEquals(
            ParkingFailure.SESSION_ALREADY_CLOSED,
            exception.getFailure()
        );

        verify(parkingSessionRepo)
            .existsById_LotIdAndPlateNumber(
                LOT_ID, PLATE_NUMBER
            );

        verifyNoInteractions(
            lot,
            parkingSpaceRepo,
            entityManager
        );
    }

    @Test
    void exitVehicle_whenExitTimeIsBeforeEntryTime_preservesSession() {

        ParkingLotEntity lotEntity =
            new ParkingLotEntity(LOT_ID);

        Instant futureEntryTime = CLOCK.instant()
            .plus(1, ChronoUnit.MINUTES);

        ParkingSessionEntity activeSession =
            createActiveSession(lotEntity, futureEntryTime);

        when(parkingLotRepo.findByIdForUpdate(LOT_ID))
            .thenReturn(Optional.of(lotEntity));

        when(parkingSessionRepo
            .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                LOT_ID, PLATE_NUMBER
            ))
            .thenReturn(Optional.of(activeSession));

        assertThrows(
            IllegalArgumentException.class,
            () -> service.exitVehicle(LOT_ID, PLATE_NUMBER)
        );

        // The session must remain active after validation fails
        assertNull(activeSession.getExitTime());
        assertNull(activeSession.getParkingFeeKrw());

        assertEquals(
            futureEntryTime,
            activeSession.getEntryTime()
        );

        verifyNoInteractions(
            lot,
            parkingSpaceRepo,
            entityManager
        );
    }

    // ==================================================
    // Legacy Read Operation Tests
    // Retained until persistence migration is complete.
    // ==================================================

    @Test
    void getSpaceSummary_returnsSummaryFromLot() {

        SpaceSummary expected =
            new SpaceSummary(45, 5, 40);

        when(lot.getSpaceSummary()).thenReturn(expected);

        SpaceSummary actual =
            service.getSpaceSummary(LOT_ID);

        assertEquals(expected, actual);

        verify(lot).getSpaceSummary();
    }

    @Test
    void getParkingSession_returnsSnapshotFromLot() {

        long sessionId = 42L;

        ParkingSessionSnapshot expected =
            new ParkingSessionSnapshot(
                sessionId,
                PLATE_NUMBER,
                CLOCK.instant(),
                null,
                null,
                2,
                3
            );

        when(lot.getParkingSession(sessionId))
            .thenReturn(expected);

        ParkingSessionSnapshot actual =
            service.getParkingSession(LOT_ID, sessionId);

        assertEquals(expected, actual);

        verify(lot).getParkingSession(sessionId);
    }

    @Test
    void getParkingHistory_returnsHistoryFromLot() {

        List<ParkingSessionSnapshot> expected = List.of(
            new ParkingSessionSnapshot(
                41L,
                PLATE_NUMBER,
                CLOCK.instant().minusSeconds(3600),
                CLOCK.instant(),
                3000L,
                1,
                2
            ),
            new ParkingSessionSnapshot(
                42L,
                PLATE_NUMBER,
                CLOCK.instant().plusSeconds(60),
                null,
                null,
                2,
                3
            )
        );

        when(lot.getParkingHistory(PLATE_NUMBER))
            .thenReturn(expected);

        List<ParkingSessionSnapshot> actual =
            service.getParkingHistory(LOT_ID, PLATE_NUMBER);

        assertEquals(expected, actual);

        verify(lot).getParkingHistory(PLATE_NUMBER);
    }

    @Test
    void getFloorSummaries_returnsSummariesFromLot() {

        List<FloorSummary> expected = List.of(
            new FloorSummary(
                1, new SpaceSummary(2, 2, 0)
            ),
            new FloorSummary(
                2, new SpaceSummary(3, 1, 2)
            )
        );

        when(lot.getFloorSummaries()).thenReturn(expected);

        List<FloorSummary> actual =
            service.getFloorSummaries(LOT_ID);

        assertEquals(expected, actual);

        verify(lot).getFloorSummaries();
    }

    @Test
    void getFloorSpaces_returnsSpacesFromLot() {

        int floorNumber = 2;

        List<ParkingSpaceSnapshot> expected = List.of(
            new ParkingSpaceSnapshot(
                3,
                floorNumber,
                1,
                ParkingSpaceState.OCCUPIED
            ),
            new ParkingSpaceSnapshot(
                4,
                floorNumber,
                2,
                ParkingSpaceState.AVAILABLE
            )
        );

        when(lot.getFloorSpaces(floorNumber))
            .thenReturn(expected);

        List<ParkingSpaceSnapshot> actual =
            service.getFloorSpaces(LOT_ID, floorNumber);

        assertEquals(expected, actual);

        verify(lot).getFloorSpaces(floorNumber);
    }

    @Test
    void getSpaceSummary_whenLotNotFound_throwsException() {

        ParkingException exception = assertThrows(
            ParkingException.class,
            () -> service.getSpaceSummary(UNKNOWN_LOT_ID)
        );

        assertEquals(
            ParkingFailure.LOT_NOT_FOUND,
            exception.getFailure()
        );

        verifyNoInteractions(lot);
    }

    @Test
    void getParkingSession_propagatesDomainException() {

        long sessionId = 999L;

        ParkingException expected = new ParkingException(
            ParkingFailure.SESSION_NOT_FOUND,
            "Parking session not found: " + sessionId
        );

        when(lot.getParkingSession(sessionId))
            .thenThrow(expected);

        ParkingException actual = assertThrows(
            ParkingException.class,
            () -> service.getParkingSession(LOT_ID, sessionId)
        );

        assertSame(expected, actual);
    }
}
