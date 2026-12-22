package com.parkflow.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.parkflow.domain.FloorSummary;
import com.parkflow.domain.ParkingEntryResult;
import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.ParkingSpaceSnapshot;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.domain.Vehicle;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;
import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.repository.ParkingFloorRepository;
import com.parkflow.persistence.repository.ParkingLotRepository;
import com.parkflow.persistence.repository.ParkingSessionRepository;
import com.parkflow.persistence.repository.ParkingSpaceRepository;

@Service 
public class ParkingService {
    private final Map<Integer, ParkingLot> parkingLots;
    private final Clock clock;

    private final ParkingLotRepository parkingLotRepo;
    private final ParkingFloorRepository parkingFloorRepo;
    private final ParkingSpaceRepository parkingSpaceRepo;
    private final ParkingSessionRepository parkingSessionRepo;

    public ParkingService(
        Clock clock, 
        Map<Integer, ParkingLot> parkingLots, 
        ParkingLotRepository parkingLotRepo,
        ParkingFloorRepository parkingFloorRepo,
        ParkingSpaceRepository parkingSpaceRepo,
        ParkingSessionRepository parkingSessionRepo
    ) {
        this.clock = clock;
        this.parkingLots = parkingLots;
        this.parkingLotRepo = parkingLotRepo;
        this.parkingFloorRepo = parkingFloorRepo;
        this.parkingSpaceRepo = parkingSpaceRepo;
        this.parkingSessionRepo = parkingSessionRepo;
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

    public ParkingEntryResult enterVehicle(int lotId, String plateNumber) {
        ParkingLot lot = requireLot(lotId);

        Vehicle car = new Vehicle(plateNumber);

        return lot.enter(car, clock);
    }

    public ParkingExitResult exitVehicle(int lotId, String plateNumber) {
        ParkingLot lot = requireLot(lotId);

        Vehicle car = new Vehicle(plateNumber);

        return lot.exit(car, clock);

    }

    public ParkingSessionSnapshot getParkingSession(int lotId, long sessionId) {
        ParkingLot lot = requireLot(lotId);

        return lot.getParkingSession(sessionId);
    }

    public List<ParkingSessionSnapshot> getParkingHistory(int lotId, String plateNumber) {
        ParkingLot lot = requireLot(lotId);

        return lot.getParkingHistory(plateNumber);
    }

    public List<FloorSummary> getFloorSummaries(int lotId) {
        ParkingLot lot = requireLot(lotId);

        return lot.getFloorSummaries();
    }

    public List<ParkingSpaceSnapshot> getFloorSpaces(int lotId, int floorNumber) {
        ParkingLot lot = requireLot(lotId);

        return lot.getFloorSpaces(floorNumber);
    }
}
