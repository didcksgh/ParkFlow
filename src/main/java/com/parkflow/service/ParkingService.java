package com.parkflow.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingFeePolicy;
import com.parkflow.domain.ParkingRecord;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpace;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.ParkingSpaceState;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.domain.Vehicle;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.persistence.entity.ParkingFloorEntity;
import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.entity.ParkingSessionEntity;
import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.entity.id.ParkingFloorId;
import com.parkflow.persistence.entity.id.ParkingSessionId;
import com.parkflow.persistence.mapper.ParkingRecordMapper;
import com.parkflow.persistence.mapper.ParkingSpaceMapper;
import com.parkflow.persistence.repository.FloorSpaceCount;
import com.parkflow.persistence.repository.ParkingFloorRepository;
import com.parkflow.persistence.repository.ParkingLotRepository;
import com.parkflow.persistence.repository.ParkingSessionRepository;
import com.parkflow.persistence.repository.ParkingSpaceRepository;
import com.parkflow.validation.LicensePlateRules;

import jakarta.persistence.EntityManager;

@Service 
public class ParkingService {
    private final Clock clock;

    private final ParkingLotRepository parkingLotRepo;
    private final ParkingFloorRepository parkingFloorRepo;
    private final ParkingSpaceRepository parkingSpaceRepo;
    private final ParkingSessionRepository parkingSessionRepo;
    private final EntityManager entityManager;

    public ParkingService(
        Clock clock, 
        ParkingLotRepository parkingLotRepo,
        ParkingFloorRepository parkingFloorRepo,
        ParkingSpaceRepository parkingSpaceRepo,
        ParkingSessionRepository parkingSessionRepo,
        EntityManager entityManager
    ) {
        this.clock = clock;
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

    private ParkingSessionEntity requireSessionEntity(
        int lotId,
        long sessionId
    ) {
        ParkingSessionId is = new ParkingSessionId(lotId, sessionId);

        return parkingSessionRepo
            .findById(is)
            .orElseThrow(() -> new ParkingException(
                ParkingFailure.SESSION_NOT_FOUND, 
                "Parking session not found: " + sessionId
            ));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ParkingSessionSnapshot updatePlateNumber(
        int lotId,
        long sessionId,
        String newPlateNumber
    ) {
        if(!LicensePlateRules.isValid(newPlateNumber)) {
            throw new ParkingException(
                ParkingFailure.PLATE_NUMBER_INVALID, 
                "Invalid plate number.s"
            );
        }

        requireLockedLot(lotId);

        ParkingSessionEntity session = requireSessionEntity(lotId, sessionId);

        if(session.getPlateNumber().equals(newPlateNumber)) {
            return ParkingRecordMapper.toSnapshot(session);
        }

        if(session.isActive()) {
            boolean isParked = parkingSessionRepo
                .findById_LotIdAndPlateNumberAndExitTimeIsNull(
                    lotId,
                    newPlateNumber
                )
                .isPresent();

            if(isParked) {
                throw new ParkingException(
                    ParkingFailure.VEHICLE_ALREADY_PARKED, 
                    "Vehicle already parked."
                );
            }
        }

        session.updatePlateNumber(newPlateNumber);

        return ParkingRecordMapper.toSnapshot(session);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ParkingSpaceSnapshot reaassignParkingSpace(
        int lotId,
        long sessionId
    ) {
        requireLockedLot(lotId);
        ParkingSessionEntity session = requireSessionEntity(lotId, sessionId);

        if(!session.isActive()) {
            throw new ParkingException(
                ParkingFailure.SESSION_ALREADY_CLOSED, 
                "Vehicle already exited."
            );
        }

        List<ParkingSpaceEntity> availableSpaces = parkingSpaceRepo
            .findAvailableSpacesByLotId(
                lotId, 
                PageRequest.of(0, 1)
            );

        if(availableSpaces.isEmpty()) {
            throw new ParkingException(
                ParkingFailure.LOT_FULL, 
                "No alternative parking space is available."
            );
        }
        ParkingSpaceEntity newSpace = availableSpaces.getFirst();
        session.reassignParkingSpace(newSpace);

        return new ParkingSpaceSnapshot(
            newSpace.getId().getSpaceId(),
            newSpace.getFloorNumber(),
            newSpace.getSpaceNumber(),
            ParkingSpaceState.OCCUPIED
        );
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteParkingSession(int lotId, long sessionId) {
        requireLotEntity(lotId);
        ParkingSessionEntity session = requireSessionEntity(lotId, sessionId);

        parkingSessionRepo.delete(session);
    }

    @Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
    )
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

    @Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
    )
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

    @Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
    )
    public SpaceSummary getSpaceSummary(int lotId) {
       requireLotEntity(lotId);

        int total = Math.toIntExact(parkingSpaceRepo.countById_LotId(lotId));
        int occupied = Math.toIntExact(parkingSessionRepo.countById_LotIdAndExitTimeIsNull(lotId));


        return new SpaceSummary(total, occupied, total - occupied);
    }

    @Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
    )
    public List<FloorSummary> getFloorSummaries(int lotId) {
        requireLotEntity(lotId);

        List<FloorSummary> summaries = new ArrayList<>();

        List<ParkingFloorEntity> floors = parkingFloorRepo.findById_LotIdOrderById_FloorNumberAsc(lotId);
        List<FloorSpaceCount> total = parkingSpaceRepo.countSpacesByFloor(lotId);
        List<FloorSpaceCount> occupied = parkingSessionRepo.countOccupiedSpacesByFloor(lotId);
        Map<Integer, Long> totalMap = new HashMap<>();
        Map<Integer, Long> occupiedMap = new HashMap<>();

        for(FloorSpaceCount t : total) {
            totalMap.put(t.getFloorNumber(), t.getSpaceCount());
        }

        for(FloorSpaceCount o : occupied) {
            occupiedMap.put(o.getFloorNumber(), o.getSpaceCount());

        }

        for(ParkingFloorEntity entity : floors) {
            int floorNumber = entity.getId().getFloorNumber();
            int t = Math.toIntExact(totalMap.getOrDefault(floorNumber, 0L));
            int o = Math.toIntExact(occupiedMap.getOrDefault(floorNumber, 0L));

            summaries.add(new FloorSummary(floorNumber, new SpaceSummary(t, o, t- o)));
        }
        return List.copyOf(summaries);
    }

    @Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
    )
    public List<ParkingSpaceSnapshot> getFloorSpaces(int lotId, int floorNumber) {
        requireLotEntity(lotId);

        if(!parkingFloorRepo.existsById(new ParkingFloorId(lotId, floorNumber))) {
            throw new ParkingException(
                ParkingFailure.FLOOR_NOT_FOUND, 
                "Parking floor is not found: " + floorNumber
            );
        }

        List<ParkingSpaceEntity> spaces = parkingSpaceRepo
            .findById_LotIdAndFloorNumberOrderBySpaceNumberAsc(
                lotId, 
                floorNumber
            );
        
        Set<Integer> occupiedSpaces = parkingSessionRepo
            .findOccupiedSpaceIdsByFloor(
                lotId, 
                floorNumber
            );

        List<ParkingSpaceSnapshot> snapshots = new ArrayList<>();

        for(ParkingSpaceEntity entity : spaces) {
            int spaceId = entity.getId().getSpaceId();
            ParkingSpaceState state = occupiedSpaces.contains(spaceId) ? 
                ParkingSpaceState.OCCUPIED : ParkingSpaceState.AVAILABLE;
            snapshots.add(new ParkingSpaceSnapshot(
                spaceId, 
                entity.getFloorNumber(), 
                entity.getSpaceNumber(), 
                state)
            );
        }
        return List.copyOf(snapshots);
    }
}
