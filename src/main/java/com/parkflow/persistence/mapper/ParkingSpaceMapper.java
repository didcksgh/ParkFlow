package com.parkflow.persistence.mapper;

import com.parkflow.domain.ParkingSpace;
import com.parkflow.persistence.entity.ParkingSpaceEntity;

public class ParkingSpaceMapper {
    private ParkingSpaceMapper() {}
    public static final ParkingSpace toDomain(ParkingSpaceEntity entity, boolean isOccupied) {
        return ParkingSpace.restore(
            entity.getId().getSpaceId(), 
            entity.getFloorNumber(), 
            entity.getSpaceNumber(), 
            isOccupied
        );
    }
}
