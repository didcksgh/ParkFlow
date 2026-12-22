package com.parkflow.persistence.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.parkflow.persistence.entity.ParkingFloorEntity;
import com.parkflow.persistence.entity.id.ParkingFloorId;

public interface ParkingFloorRepository extends 
        JpaRepository<ParkingFloorEntity, ParkingFloorId>{
        
        public List<ParkingFloorEntity> findById_LotIdOrderById_FloorNumberAsc(int lotId);
}
