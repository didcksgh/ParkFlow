package com.parkflow.persistence.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

import com.parkflow.persistence.entity.ParkingSpaceEntity;
import com.parkflow.persistence.entity.id.ParkingSpaceId;

public interface ParkingSpaceRepository extends 
        JpaRepository<ParkingSpaceEntity, ParkingSpaceId>{
        
        //Search the entire floors        
        public List<ParkingSpaceEntity> 
                findById_LotIdOrderByFloorNumberAscSpaceNumberAsc(int lotId);
        
        //Search the specific floor
        public List<ParkingSpaceEntity> 
                findById_LotIdAndFloorNumberOrderBySpaceNumberAsc(int lotId, int floorNumber);

        //Search the available spaces
        @Query("""
                SELECT ps
                FROM ParkingSpaceEntity ps
                WHERE ps.id.lotId = :lotId
                AND NOT EXISTS (
                        SELECT 1
                        FROM ParkingSessionEntity sess 
                        WHERE sess.id.lotId = ps.id.lotId AND
                        sess.spaceId = ps.id.spaceId AND
                        sess.exitTime IS NULL
                )
                ORDER BY ps.floorNumber ASC, ps.spaceNumber ASC       
        """)
        public List<ParkingSpaceEntity> findAvailableSpacesByLotId(
                @Param("lotId") int lotId,
                Pageable pageable
        );
} 