package com.parkflow.domain;
public class ParkingFloor {
    private int floor;
    private int space;

    public ParkingFloor(int floor, int space) {
        this.floor = floor;
        this.space = space;
    }

    public int getFloor() {
        return floor;
    }

    public int getSpace() {
        return space;
    }
    
    public void setSpace(int space) {
        this.space = space;
    }
}
