package com.parkflow.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingFeePolicy;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.ParkingRecord;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpace;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.domain.Vehicle;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.entity.ParkingSessionEntity;
import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.entity.id.ParkingSessionId;
import com.parkflow.persistence.mapper.ParkingRecordMapper;
import com.parkflow.persistence.mapper.ParkingSpaceMapper;
import com.parkflow.persistence.repository.ParkingFloorRepository;
import com.parkflow.persistence.repository.ParkingLotRepository;
import com.parkflow.persistence.repository.ParkingSessionRepository;
import com.parkflow.persistence.repository.ParkingSpaceRepository;

import jakarta.persistence.EntityManager;

@Service 
public class ParkingService {
    private final Map<Integer, ParkingLot> parkingLots;
    private final Clock clock;

    private final ParkingLotRepository parkingLotRepo;
    private final ParkingFloorRepository parkingFloorRepo;
    private final ParkingSpaceRepository parkingSpaceRepo;
    private final ParkingSessionRepository parkingSessionRepo;
    private final EntityManager entityManager;

    public ParkingService(
        Clock clock, 
        Map<Integer, ParkingLot> parkingLots, 
        ParkingLotRepository parkingLotRepo,
        ParkingFloorRepository parkingFloorRepo,
        ParkingSpaceRepository parkingSpaceRepo,
        ParkingSessionRepository parkingSessionRepo,
        EntityManager entityManager
    ) {
        this.clock = clock;
        this.parkingLots = parkingLots;
        this.parkingLotRepo = parkingLotRepo;
        this.parkingFloorRepo = parkingFloorRepo;
        this.parkingSpaceRepo = parkingSpaceRepo;
        this.parkingSessionRepo = parkingSessionRepo;
        this.entityManager = entityManager;
    }

    private ParkingLotEntity requireLotEntity(int lotId) {
        ParkingLotEntity requireLot = parkingLotRepo
                        .findById(lotId)
                        .orElseThrow(() -> new ParkingException(
                            ParkingFailure.LOT_NOT_FOUND, 
                            "Parking lot not found: " + lotId)
                        );

        return requireLot;
    }

    private ParkingLotEntity requireLockedLot(int lotId) {
        ParkingLotEntity requireLot = parkingLotRepo
                        .findByIdForUpdate(lotId)
                        .orElseThrow(() -> new ParkingException(
                            ParkingFailure.LOT_NOT_FOUND, 
                            "Parking lot not found: " + lotId)
                        );

        return requireLot;
    }

    private ParkingLot requireLot(int lotId) {
        //search the parking lot with the parking lot id
        ParkingLot lot = parkingLots.get(lotId);

        //if the lotId is not registered in the pakring lots map
        ///throw the exception
        if(lot == null) {
            throw new ParkingException(ParkingFailure.LOT_NOT_FOUND, "Parking lot not found: " + lotId);
        }

        return lot; 
    }

    public SpaceSummary getSpaceSummary(int lotId) {
        ParkingLot lot = requireLot(lotId);

        return lot.getSpaceSummary();

    }

    @Transactional
    public ParkingEntryResult enterVehicle(int lotId, String plateNumber) {
        ParkingLotEntity lot = requireLockedLot(lotId);

        Vehicle car = new Vehicle(plateNumber);

        //check if the vehicle is already parked
        if(parkingSessionRepo
                .findById_LotIdAndPlateNumberAndExitTimeIsNull(lotId, car.getPlateNumber())
                .isPresent()
            ) {
                throw new ParkingException(
                    ParkingFailure.VEHICLE_ALREADY_PARKED, 
                    "Vehicle already parked."
                );
        }

        List<ParkingSpaceEntity> spaceEntity = parkingSpaceRepo
                            .findAvailableSpacesByLotId(lotId, PageRequest.of(0, 1));

        if(spaceEntity.isEmpty()) {
            throw new ParkingException(
                ParkingFailure.LOT_FULL,
                "Parking lot is full."
            );

        }

        ParkingSpaceEntity space = spaceEntity.getFirst();
                            
        long sessionId = lot.issueSessionId();

        ParkingSessionEntity sessionEntity = new ParkingSessionEntity(
            space, 
            sessionId, 
            car.getPlateNumber(), 
            Instant.now(clock)
        );

        entityManager.persist(sessionEntity);

        return new ParkingEntryResult(sessionId, space.getFloorNumber(), space.getSpaceNumber());
    }

    @Transactional
    public ParkingExitResult exitVehicle(int lotId, String plateNumber) {
        requireLockedLot(lotId);
        Vehicle car = new Vehicle(plateNumber);

        Optional<ParkingSessionEntity> sessionEntity = parkingSessionRepo
                        .findById_LotIdAndPlateNumberAndExitTimeIsNull(lotId, car.getPlateNumber());
        if(sessionEntity.isEmpty()) {
            if(parkingSessionRepo.existsById_LotIdAndPlateNumber(lotId, car.getPlateNumber())) {
                throw new ParkingException(
                    ParkingFailure.SESSION_ALREADY_CLOSED, 
                    "Vehicle already exited."
                );
            }
            throw new ParkingException(
                ParkingFailure.SESSION_NOT_FOUND, 
                "Parking session not found for the plate: " 
                + car.getPlateNumber()
            );
        }

        ParkingSessionEntity session = sessionEntity.get();

        ParkingSpace space = ParkingSpaceMapper.toDomain(session.getParkingSpace(), true);
        ParkingRecord record = ParkingRecordMapper.toDomain(session, space);

        Instant exitTime = Instant.now(clock);

        long parkingFeeKrw = ParkingFeePolicy.calculateFee(record.getEnter(), exitTime);

        record.completeExit(exitTime, parkingFeeKrw);
        session.applyExit(record.getOut(), record.getFee());

        long parkingDurationMin = Duration.between(record.getEnter(), record.getOut()).toMinutes();

        return new ParkingExitResult(parkingDurationMin, parkingFeeKrw);

    }

    @Transactional(readOnly = true)
    public ParkingSessionSnapshot getParkingSession(int lotId, long sessionId) {
        requireLotEntity(lotId);

        ParkingSessionId id = new ParkingSessionId(lotId, sessionId);

        ParkingSessionEntity session = parkingSessionRepo
                                        .findById(id)
                                        .orElseThrow(() -> new ParkingException(
                                            ParkingFailure.SESSION_NOT_FOUND, 
                                            "Parking session not found: " + sessionId
                                        ));
        
        return ParkingRecordMapper.toSnapshot(session);
    }

    @Transactional(readOnly = true)
    public List<ParkingSessionSnapshot> getParkingHistory(int lotId, String plateNumber) {
        requireLotEntity(lotId);
        Vehicle car = new Vehicle(plateNumber);

        List<ParkingSessionEntity> entities = parkingSessionRepo
                                                .findById_LotIdAndPlateNumberOrderByEntryTimeDescId_SessionIdDesc(
                                                    lotId, 
                                                    car.getPlateNumber()
                                                );
        
        List<ParkingSessionSnapshot> history = new ArrayList<>();
        for(ParkingSessionEntity entity : entities) {
            history.add(ParkingRecordMapper.toSnapshot(entity));
        }
        return List.copyOf(history);
    }

    @Transactional(readOnly = true)
    public List<FloorSummary> getFloorSummaries(int lotId) {
        ParkingLot lot = requireLot(lotId);

        return lot.getFloorSummaries();
    }

    @Transactional(readOnly = true)
    public List<ParkingSpaceSnapshot> getFloorSpaces(int lotId, int floorNumber) {
        ParkingLot lot = requireLot(lotId);

        return lot.getFloorSpaces(floorNumber);
    }
}
