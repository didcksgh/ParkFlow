package com.parkflow.service;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.parkflow.domain.ParkingExitResult;
import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.ParkingSessionSnapshot;
import com.parkflow.domain.SpaceSummary;
import com.parkflow.domain.Vehicle;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

@Service 
public class ParkingService {
    private final Map<Integer, ParkingLot> parkingLots;
    private final Clock clock;

    public ParkingService(Clock clock) {
        this.clock = clock;
        this.parkingLots = new HashMap<>();

        //Set the parkinglot with 3 floors and 15 spaces for each floor
        int totalFloor = 3;
        int space = 15;
        ParkingLot lot = new ParkingLot(totalFloor);

        //floor starts from 1
        for(int i = 1; i <= totalFloor; i++) {
            lot.setFloorSpace(i, space);
        }

        //set the parking lot's id as 1
        int lotId = 1;
        parkingLots.put(lotId, lot);
        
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

    public long enterVehicle(int lotId, String plateNumber) {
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
}
