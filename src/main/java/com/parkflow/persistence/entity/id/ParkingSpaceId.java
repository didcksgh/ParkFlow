package com.parkflow.persistence.entity.id;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;

public class ParkingSpaceId implements Serializable{
    @Column(name = "lot_id")
    private int lotId;
    @Column (name = "space_id")
    private int spaceId;
    //serial version
    private static final long serialVersionUID = 1L;

    protected ParkingSpaceId() {}

    public ParkingSpaceId(int lotId, int spaceId) {
        this.lotId = lotId;
        this.spaceId = spaceId;
    }

    public int getLotId() {
        return lotId;
    }

    public int getSpaceId() {
        return spaceId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if(o == null || getClass() != o.getClass()) return false;

        ParkingSpaceId pfi = (ParkingSpaceId) o;
        return lotId == pfi.lotId && spaceId == pfi.spaceId;
    }

    @Override
    public int hashCode() {
        return Objects.hash(lotId, spaceId);
    }     
}
