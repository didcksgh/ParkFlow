package com.parkflow.persistence.mapper;

import com.parkflow.domain.ParkingRecord;
import com.parkflow.domain.ParkingSpace;
import com.parkflow.persistence.entity.ParkingSessionEntity;

public final class ParkingRecordMapper {
    private ParkingRecordMapper() {}
    public static ParkingRecord toDomain(
        ParkingSessionEntity entity,
        ParkingSpace space
    ) {
        return ParkingRecord.restore(
            entity.getId().getSessionId(), 
            entity.getPlateNumber(), 
            entity.getEntryTime(), 
            entity.getExitTime(), 
            entity.getParkingFeeKrw() == null ? null : entity.getParkingFeeKrw().longValue(), 
            space
        );
    }
}
