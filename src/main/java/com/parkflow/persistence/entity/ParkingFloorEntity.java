package com.parkflow.persistence.entity;

import com.parkflow.persistence.entity.id.ParkingFloorId;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

@Entity
@Table(name = "parking_floor")
public class ParkingFloorEntity {
    @EmbeddedId
    private ParkingFloorId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("lotId")
    @JoinColumn(name = "lot_id", nullable = false)
    private ParkingLotEntity parkingLot;

    protected ParkingFloorEntity() {}

    public ParkingFloorEntity(ParkingLotEntity parkingLot, int floorNumber) {
        this.id = new ParkingFloorId(parkingLot.getLotId(), floorNumber);
        this.parkingLot = parkingLot;
    }

    public ParkingFloorId getId() {
        return id;
    }

    public ParkingLotEntity getParkingLot() {
        return parkingLot;
    }
}
