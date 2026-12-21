package com.parkflow.persistence.entity.id;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class ParkingSessionId implements Serializable{
    @Column(name = "lot_id")
    private int lotId;
    @Column (name = "session_id")
    private long sessionId;
    //serial version
    private static final long serialVersionUID = 1L;

    protected ParkingSessionId() {}

    public ParkingSessionId(int lotId, long sessionId) {
        this.lotId = lotId;
        this.sessionId = sessionId;
    }

    public int getLotId() {
        return lotId;
    }

    public long getSessionId() {
        return sessionId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if(o == null || getClass() != o.getClass()) return false;

        ParkingSessionId pfi = (ParkingSessionId) o;
        return lotId == pfi.lotId && sessionId == pfi.sessionId;
    }

    @Override
    public int hashCode() {
        return Objects.hash(lotId, sessionId);
    } 
}
