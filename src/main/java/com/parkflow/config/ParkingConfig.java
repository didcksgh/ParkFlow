package com.parkflow.config;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.parkflow.domain.ParkingLot;
import com.parkflow.domain.SequentialAllocationStrategy;

@Configuration 
public class ParkingConfig {
    private final Map<Integer, ParkingLot> parkingLots;

    public ParkingConfig() {
        this.parkingLots = new HashMap<>();

        List<Integer> floorCapacities = List.of(15, 15, 15);

        ParkingLot lot = new ParkingLot(floorCapacities, new SequentialAllocationStrategy());

        parkingLots.put(1, lot);
    }

    @Bean 
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public Map<Integer, ParkingLot> parkingLots() {
        return parkingLots;
    }
}
