package com.parkflow.persistence.entity.id;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class ParkingFloorId implements Serializable{
    @Column(name = "lot_id")
    private int lotId;
    @Column (name = "floor_number")
    private int floorNumber;
    //serial version
    private static final long serialVersionUID = 1L;

    protected ParkingFloorId() {}

    public ParkingFloorId(int lotId, int floorNumber) {
        this.lotId = lotId;
        this.floorNumber = floorNumber;
    }

    public int getLotId() {
        return lotId;
    }

    public int getFloorNumber() {
        return floorNumber;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if(o == null || getClass() != o.getClass()) return false;

        ParkingFloorId pfi = (ParkingFloorId) o;
        return lotId == pfi.lotId && floorNumber == pfi.floorNumber;
    }

    @Override
    public int hashCode() {
        return Objects.hash(lotId, floorNumber);
    } 
}
