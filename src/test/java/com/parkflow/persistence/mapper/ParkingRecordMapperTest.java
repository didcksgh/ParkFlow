package com.parkflow.persistence.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.parkflow.domain.ParkingRecord;
import com.parkflow.domain.ParkingSpace;
import com.parkflow.persistence.entity.ParkingFloorEntity;
import com.parkflow.persistence.entity.ParkingLotEntity;
import com.parkflow.persistence.entity.ParkingSessionEntity;
import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.entity.id.ParkingSessionId;

class ParkingRecordMapperTest {
    @Test
    void toDomain_whenSessionIsActive_preservesNullFee() {
        ParkingLotEntity lot = new ParkingLotEntity(1);
        ParkingFloorEntity floor = new ParkingFloorEntity(lot, 2);
        ParkingSpaceEntity space = new ParkingSpaceEntity(floor, 1, 3);
        ParkingSessionEntity entity = new ParkingSessionEntity(
            space, 
            1, 
            "123가4567", 
            Instant.parse("2026-11-05T10:00:00Z")
        );

        ParkingSpace domainSpace = new ParkingSpace(23, 2, 3);

        ParkingRecord record = ParkingRecordMapper.toDomain(
            entity, 
            domainSpace
        );
        
        assertEquals(1, record.getSessionId());
        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), record.getEnter());
        assertEquals("123가4567", record.getPlateNumber());
        assertNull(record.getOut());
        assertNull(record.getFee());
    }

    @Test
    void toDomain_whenSessionIsClosed_convertsFeeToLong() {
        ParkingSessionEntity entity = mock(ParkingSessionEntity.class);

        when(entity.getPlateNumber())
            .thenReturn("123가4567");
        when(entity.getEntryTime())
            .thenReturn(Instant.parse("2026-11-05T10:00:00Z"));
        when(entity.getId())
            .thenReturn(new ParkingSessionId(1, 130L));

        when(entity.getExitTime())
            .thenReturn(Instant.parse("2026-11-05T11:35:00Z"));

        when(entity.getParkingFeeKrw())
            .thenReturn(7000);

        ParkingSpace domainSpace = new ParkingSpace(23, 2, 3);

        ParkingRecord record = ParkingRecordMapper.toDomain(
            entity, 
            domainSpace
        );
        
        assertEquals(130L, record.getSessionId());
        assertEquals(Instant.parse("2026-11-05T10:00:00Z"), record.getEnter());
        assertEquals("123가4567", record.getPlateNumber());
        assertEquals(Instant.parse("2026-11-05T11:35:00Z"), record.getOut());
        assertEquals(7000L, record.getFee());
    }
}
