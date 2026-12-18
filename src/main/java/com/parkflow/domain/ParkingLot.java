package com.parkflow.domain;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;


public class ParkingLot {
    private final Map<Integer, ParkingFloor> lot;
    private final Map<String, List<ParkingRecord>> recordsByPlate;
    private final Map<Long, ParkingRecord> recordsById;
    private long nextSessionId = 1;
    
    private final static int GRACE_PERIOD = 30;
    private final static int FARE = 1000;
    private final static int MINUTES = 10;

    private final AllocationStrategy allocationStrategy;

    public ParkingLot(
        List<Integer> floorCapacities,
        AllocationStrategy allocationStrategy
    ) {
        //check arguoment validity
        if(floorCapacities == null) {
            throw new IllegalArgumentException("List of floor capacities can't be null.");
        }

        for(int i = 0; i < floorCapacities.size(); i++) {
            if(floorCapacities.get(i) == null || floorCapacities.get(i) < 0) {
                throw new IllegalArgumentException("Capacity can't be null or negative.");
            }
        }

        if(allocationStrategy == null) {
            throw new IllegalArgumentException("Allocation strategy can't be null.");
        }

        //create the parking lot
        int nextSpaceId = 1;

        lot = new HashMap<>();

        for(int i = 0; i < floorCapacities.size(); i++) {
            List<ParkingSpace> ps = new ArrayList<>();
            for(int c = 0; c < floorCapacities.get(i); c++) {
                ps.add(new ParkingSpace(nextSpaceId++, i + 1, c + 1));
            }
            lot.put(i + 1, new ParkingFloor(i + 1, ps));
        }

        recordsById = new HashMap<>();
        recordsByPlate = new HashMap<>();
        this.allocationStrategy = allocationStrategy;
    }

    private List<ParkingFloor> getOrderedFloors() {
        List<ParkingFloor> list = new ArrayList<>();

        for(int floorNumber = 0; floorNumber < lot.size(); floorNumber++) {
            list.add(lot.get(floorNumber + 1));
        }
        return List.copyOf(list);
    }

    public synchronized List<FloorSummary> getFloorSummaries() {
        List<FloorSummary> floorSummary = new ArrayList<>();

        for(ParkingFloor floor : getOrderedFloors()) {
            floorSummary.add(new FloorSummary(floor.getFloorNumber(), floor.getSpaceSummary()));
        }

        return List.copyOf(floorSummary);
    }
    
    public synchronized SpaceSummary getSpaceSummary() {
        int total = 0;
        int available = 0;
        int occupied = 0;

        for(ParkingFloor floor : lot.values()) {
            SpaceSummary summary = floor.getSpaceSummary();

            total += summary.totalSpaceCount();
            available += summary.availableSpaceCount();
            occupied += summary.occupiedSpaceCount();
        }

        return new SpaceSummary(
            total,
            occupied,
            available
        );
    }

    public synchronized List<ParkingSpaceSnapshot> getFloorSpaces(int floorNumber) {
        ParkingFloor floor = lot.get(floorNumber);
        if(floor == null) {
            throw new ParkingException(
                ParkingFailure.FLOOR_NOT_FOUND, 
                "Parking floor is not found."
            );
        }

        return floor.getSpaceSnapshots();
    }

    public synchronized ParkingEntryResult enter(Vehicle car, Clock entryTime) {
        String plateNumber = car.getPlateNumber();

        //Prevent duplicate entry when an active session already exists
        if(findActiveSession(plateNumber).isPresent()) {
            throw new ParkingException(
                ParkingFailure.VEHICLE_ALREADY_PARKED, 
                "Vehicle already parked: " + plateNumber
            );
        }
        

        //search the available space
        ParkingSpace selectedSpace = allocationStrategy
        .findAvailableSpace(getOrderedFloors())
        .orElseThrow(() -> new ParkingException(
                ParkingFailure.LOT_FULL,
                "Parking lot full."
            )
        );
        
        long sessionId = nextSessionId++;

        ParkingRecord record = new ParkingRecord(
            sessionId, 
            plateNumber, 
            entryTime, 
            selectedSpace
        );

        selectedSpace.allocate();

        recordsByPlate
        .computeIfAbsent(plateNumber, key -> new ArrayList<>())
        .add(record);
        
        recordsById.put(sessionId, record);

        return new ParkingEntryResult(sessionId, selectedSpace.getFloorNumber(), selectedSpace.getSpaceNumber());
    }

    public synchronized ParkingExitResult exit(Vehicle car, Clock exitClock) {
        String plateNumber = car.getPlateNumber();
        List<ParkingRecord> records = recordsByPlate.get(plateNumber);

        if(records == null || records.isEmpty()) {
            throw new ParkingException(
                ParkingFailure.SESSION_NOT_FOUND, 
                "Parking session not found for the plate: " + plateNumber
            );
        }

        ParkingRecord activeRecord = findActiveSession(plateNumber)
        .orElseThrow(() -> new ParkingException(
            ParkingFailure.SESSION_ALREADY_CLOSED,
            "Parking session already exited.")
        );

        return exit(activeRecord.getSessionId(), exitClock);
    }

    private ParkingExitResult exit(long sessionId, Clock exitClock) {
        ParkingRecord record = recordsById.get(sessionId);

        //check if the car is in the records
        if(record == null) {
            throw new ParkingException(
                ParkingFailure.SESSION_NOT_FOUND, 
                "Parking session not found: " + sessionId
            );
        }

        //check if the car is in out record
        //For v1, there's not pre-paid system
        //the last out should be null for a valid parking car
        if(record.getOut() != null) {
            throw new ParkingException(
                ParkingFailure.SESSION_ALREADY_CLOSED, 
                "Parking session already exited: " + sessionId
            );

        }

        ParkingSpace usedSpace = record.getParkingSpace();

        if(usedSpace.isAvailable()) {
            throw new IllegalStateException(
                "Active session references an available parking space. "
                + "Session ID: " + sessionId
                + ", Space ID: " + usedSpace.getSpaceId()
            );
        }

        //record the exit time
        Instant exitTime = Instant.now(exitClock);
        
        //calculate the fee
        long fee = calculateFee(record.getEnter(), exitTime);
        record.completeExit(exitTime, fee);

        usedSpace.release();

        long parkingDurationMin = Duration.between(
            record.getEnter(), exitTime).toMinutes();

        return new ParkingExitResult(parkingDurationMin, fee);
    }

    private long calculateFee(Instant in, Instant out) {
        long min = Duration.between(in, out).toMinutes();

        min -= GRACE_PERIOD;

        if(min <= 0) {
            return 0;
        }
        long remain = min % MINUTES;
        long quo = min / MINUTES;

        if(remain != 0) {
            quo++;
        }

        return FARE * quo;
    }
    public synchronized ParkingSessionSnapshot getParkingSession(long sessionId) {
        ParkingRecord record = recordsById.get(sessionId);

        if(record == null) {
            throw new ParkingException(ParkingFailure.SESSION_NOT_FOUND, "Parking session not found: " + sessionId);
        }
        ParkingSpace space = record.getParkingSpace();

        return new ParkingSessionSnapshot(
            sessionId,
            record.getPlateNumber(),
            record.getEnter(),
            record.getOut(),
            record.getFee(),
            space.getFloorNumber(),
            space.getSpaceNumber()
        );
    }

    public synchronized List<ParkingSessionSnapshot> getParkingHistory(String plateNumber) {
        List<ParkingRecord> records = recordsByPlate.get(plateNumber);
        if(records == null || records.isEmpty()) {
            return List.of();
        }

        List<ParkingSessionSnapshot> snapshots = new ArrayList<>();

        for(ParkingRecord record : records) {
            snapshots.add(getParkingSession(record.getSessionId()));
        }

        return List.copyOf(snapshots);

    }

    private Optional<ParkingRecord> findActiveSession(String plateNumber) {
        List<ParkingRecord> records = recordsByPlate.get(plateNumber);

        if(records == null) return Optional.empty();

        for(ParkingRecord record : records) {
            if(record.getOut() == null) {
                return Optional.of(record);
            }
        }
        return Optional.empty();
    }
}