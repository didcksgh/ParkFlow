package com.parkflow.persistence.entity;

import java.time.Instant;

import com.parkflow.persistence.entity.id.ParkingSessionId;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "parking_session")
public class ParkingSessionEntity {
    @EmbeddedId
    private ParkingSessionId id;

    @Column(name = "space_id", nullable = false)
    private int spaceId;

    @Column(name = "plate_number", nullable = false, length = 8)
    private String plateNumber;

    @Column(name = "entry_time", nullable = false)
    private Instant entryTime;

    @Column(name = "exit_time", nullable = true)
    private Instant exitTime;

    @Column(name = "parking_fee_krw", nullable = true)
    private Integer parkingFeeKrw;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "lot_id",
        referencedColumnName = "lot_id",
        nullable = false,
        insertable = false,
        updatable = false
    )
    @JoinColumn(
        name = "space_id",
        referencedColumnName = "space_id",
        nullable = false,
        insertable = false,
        updatable = false
    ) 
    private ParkingSpaceEntity parkingSpace;

    protected ParkingSessionEntity() {}

    public ParkingSessionEntity(ParkingSpaceEntity parkingSpace, long sessionId, String plateNumber, Instant entryTime) {
        this.spaceId = parkingSpace.getId().getSpaceId();
        this.parkingSpace = parkingSpace;
        this.id = new ParkingSessionId(parkingSpace.getId().getLotId(), sessionId);
        this.plateNumber = plateNumber;
        this.entryTime = entryTime;
        this.exitTime = null;
        this.parkingFeeKrw = null;

    }

    public ParkingSessionId getId() {
        return id;
    }

    public int getSpaceId() {
        return spaceId;
    }

    public String getPlateNumber() {
        return plateNumber;
    }

    public Instant getEntryTime() {
        return entryTime;
    }

    public Instant getExitTime() {
        return exitTime;
    }

    public Integer getParkingFeeKrw() {
        return parkingFeeKrw;
    }

    public ParkingSpaceEntity getParkingSpace() {
        return parkingSpace;
    }

    public void applyExit(Instant exitTime, long parkingFeeKrw) {
        int fee = Math.toIntExact(parkingFeeKrw);

        this.exitTime = exitTime;
        this.parkingFeeKrw = fee;
    }
}
