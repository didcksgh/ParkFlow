package com.parkflow.persistence.repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

        //count active session
        public long countById_LotIdAndExitTimeIsNull(int lotId);

        @Query("""
                SELECT sess.parkingSpace.floorNumber AS floorNumber,
                        COUNT(sess) AS spaceCount
                FROM ParkingSessionEntity sess
                WHERE sess.id.lotId = :lotId
                AND sess.exitTime IS NULL
                GROUP BY sess.parkingSpace.floorNumber

        """)
        public List<FloorSpaceCount> countOccupiedSpacesByFloor(@Param("lotId") int lotId);

        @Query("""
                SELECT sess.spaceId
                FROM ParkingSessionEntity sess
                WHERE sess.id.lotId = :lotId
                AND sess.parkingSpace.floorNumber = :floorNumber
                AND sess.exitTime IS NULL    
        """)
        public Set<Integer> findOccupiedSpaceIdsByFloor(
                @Param("lotId") int lotId,
                @Param("floorNumber") int floorNumber
        );
} 
