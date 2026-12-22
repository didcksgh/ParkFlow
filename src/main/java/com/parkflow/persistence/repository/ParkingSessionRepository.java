package com.parkflow.persistence.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.parkflow.persistence.entity.ParkingSessionEntity;
import com.parkflow.persistence.entity.id.ParkingSessionId;

public interface ParkingSessionRepository extends 
        JpaRepository<ParkingSessionEntity, ParkingSessionId>{

        //Find the specific vehicle's active session
        public Optional<ParkingSessionEntity> 
                findById_LotIdAndPlateNumberAndExitTimeIsNull(int lotId, String plateNumber);

        //Find the specific vehicle's entire sessions
        public List<ParkingSessionEntity> 
                findById_LotIdAndPlateNumberOrderByEntryTimeDescId_SessionIdDesc(int lotId, String plateNumber);

        //Find the specific parking space's active session
        public Optional<ParkingSessionEntity> 
                findById_LotIdAndSpaceIdAndExitTimeIsNull(int lotId, int spaceId);

        //Find the entire parking spaces' active session
        public List<ParkingSessionEntity> 
                findById_LotIdAndExitTimeIsNull(int lotId);

        //Check if there's a session history
        public boolean existsById_LotIdAndPlateNumber(
                int lotId, String plateNumber);
} 
