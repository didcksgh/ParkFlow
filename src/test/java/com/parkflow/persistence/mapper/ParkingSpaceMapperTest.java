package com.parkflow.persistence.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.parkflow.domain.ParkingSpace;
import com.parkflow.persistence.entity.ParkingFloorEntity;
import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.entity.ParkingSpaceEntity;

class ParkingSpaceMapperTest {

    @Test
    void toDomain_whenNotOccupied_returnsAvailableSpace() {
        ParkingLotEntity lot = new ParkingLotEntity(1);
        ParkingFloorEntity floor = new ParkingFloorEntity(lot, 2);
        ParkingSpaceEntity entity = new ParkingSpaceEntity(floor, 23, 3);
        
        ParkingSpace space = ParkingSpaceMapper.toDomain(
            entity, 
            false
        );

        assertEquals(23, space.getSpaceId());
        assertEquals(2, space.getFloorNumber());
        assertEquals(3, space.getSpaceNumber());
        assertTrue(space.isAvailable());    
    }

    @Test
    void toDomain_whenOccupied_returnsOccupiedSpace() {
        ParkingLotEntity lot = new ParkingLotEntity(1);
        ParkingFloorEntity floor = new ParkingFloorEntity(lot, 2);
        ParkingSpaceEntity entity = new ParkingSpaceEntity(floor, 23, 3);

        ParkingSpace space = ParkingSpaceMapper.toDomain(
            entity, 
            true
        );

        assertEquals(23, space.getSpaceId());
        assertEquals(2, space.getFloorNumber());
        assertEquals(3, space.getSpaceNumber());
        assertFalse(space.isAvailable());    
    }
}
