package com.parkflow.persistence.entity;

import com.parkflow.persistence.entity.id.ParkingSpaceId;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "parking_space")
public class ParkingSpaceEntity {
    @EmbeddedId
    private ParkingSpaceId id;
    
    @Column(name = "floor_number", nullable = false)
    private int floorNumber;

    @Column(name = "space_number", nullable = false)
    private int spaceNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "lot_id", 
        referencedColumnName = "lot_id",
        nullable = false, 
        insertable = false, 
        updatable = false
    )
    @JoinColumn(
        name = "floor_number",
        referencedColumnName = "floor_number", 
        nullable = false, 
        insertable = false, 
        updatable = false
    )
    private ParkingFloorEntity parkingFloor;

    protected ParkingSpaceEntity() {}

    public ParkingSpaceEntity(ParkingFloorEntity parkingFloor, int spaceId, int spaceNumber) {
        this.id = new ParkingSpaceId(parkingFloor.getId().getLotId(), spaceId);
        this.parkingFloor = parkingFloor;
        this.floorNumber = parkingFloor.getId().getFloorNumber();
        this.spaceNumber = spaceNumber;
    }

    public ParkingSpaceId getId() {
        return id;
    }

    public int getFloorNumber() {
        return floorNumber;
    }

    public int getSpaceNumber() {
        return spaceNumber;
    }

    public ParkingFloorEntity getParkingFloor() {
        return parkingFloor;
    }
}
