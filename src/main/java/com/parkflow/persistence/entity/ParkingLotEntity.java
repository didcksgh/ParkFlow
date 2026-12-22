package com.parkflow.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "parking_lot")
public class ParkingLotEntity {
    @Id
    @Column(name = "lot_id", nullable = false)
    private int lotId;
    @Column(name = "next_session_id", nullable = false)
    private long nextSessionId;

    protected ParkingLotEntity() {

    }

    public ParkingLotEntity(int lotId) {
        this.lotId = lotId;
        this.nextSessionId = 1;
    }

    public int getLotId() {
        return lotId;
    }
    
    public long getNextSessionId() {
        return nextSessionId;
    }

    public long issueSessionId() {
        long sessionId = nextSessionId;

        //check if the next session id is exceeds the boundary
        nextSessionId = Math.incrementExact(nextSessionId);

        return sessionId;
    }
}