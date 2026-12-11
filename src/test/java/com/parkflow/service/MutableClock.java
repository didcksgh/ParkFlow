package com.parkflow.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

public class MutableClock extends Clock{
    private Instant currentInstant;
    private final ZoneId zoneId;

    public MutableClock(Instant initialInstant, ZoneId zoneId) {
        this.currentInstant = initialInstant;
        this.zoneId = zoneId;

    }
   
    public void setInstant(Instant newInstant) {
        this.currentInstant = newInstant;
    }

    @Override 
    public Instant instant() {
        return currentInstant;
    }
    
    @Override 
    public ZoneId getZone() {
        return zoneId;
    }

    @Override 
    public Clock withZone(ZoneId zone) {
        return new MutableClock(currentInstant, zone);

    }
}
