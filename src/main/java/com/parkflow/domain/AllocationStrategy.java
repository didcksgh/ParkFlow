package com.parkflow.domain;

import java.util.List;
import java.util.Optional;

public interface AllocationStrategy {
    Optional<ParkingSpace> findAvailableSpace(List<ParkingFloor> floors);
}
