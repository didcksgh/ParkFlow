package com.parkflow.persistence.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.parkflow.persistence.entity.ParkingLotEntity;

import jakarta.persistence.LockModeType;

public interface ParkingLotRepository extends 
        JpaRepository<ParkingLotEntity, Integer>{
        @Query("""
                SELECT pl
                FROM ParkingLotEntity pl
                WHERE pl.lotId = :lotId         
        """)
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        public Optional<ParkingLotEntity> findByIdForUpdate(
                @Param("lotId") int lotId
        );
}
