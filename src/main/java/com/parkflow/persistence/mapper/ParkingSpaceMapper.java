package com.parkflow.persistence.mapper;

import com.parkflow.domain.ParkingSpace;
import com.parkflow.persistence.entity.ParkingSpaceEntity;

public final class ParkingSpaceMapper {
    private ParkingSpaceMapper() {}
    public static ParkingSpace toDomain(ParkingSpaceEntity entity, boolean isOccupied) {
        return ParkingSpace.restore(
            entity.getId().getSpaceId(), 
            entity.getFloorNumber(), 
            entity.getSpaceNumber(), 
            isOccupied
        );
    }
}
