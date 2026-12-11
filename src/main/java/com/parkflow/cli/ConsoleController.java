package com.parkflow.cli;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.Vehicle;

public class ConsoleController {
    public static void main(String[] args) {
        int floor = 1;
        int space = 10;

        //create the parking lot
        ParkingLot parkingLot = new ParkingLot(1);
        parkingLot.setFloorSpace(floor, space);

        //car is created
        Vehicle car = new Vehicle("abc123");
        //car is entered
        Clock entryTime = Clock.fixed(
            Instant.parse("2026-11-05T10:00:00Z"),
            ZoneOffset.UTC
        );
        parkingLot.enter(car, entryTime);

        //retrieve the list of parked car
        parkingLot.printParkedCarList();

        //search the car in the parking lot
        String plateNumber1 = "abc123";
        System.out.println(parkingLot.searchCar(plateNumber1) ? "found " + plateNumber1 : "not found " + plateNumber1);
        System.out.println("The number of available lots is " + parkingLot.getavailableSpace());
        
        //car exit
        Clock exitTime = Clock.fixed(
            Instant.parse("2026-11-05T10:30:00Z"),
            ZoneOffset.UTC
            );
        long fee = parkingLot.exit(car, exitTime).parkingFeeKrw();
        System.out.println("The total parking fee is " + fee);

        parkingLot.printParkedCarList();
        System.out.println(parkingLot.searchCar(plateNumber1) ? "found " + plateNumber1 : "not found " + plateNumber1);

        System.out.println("The number of available lots is " + parkingLot.getavailableSpace());

    }
    
}
