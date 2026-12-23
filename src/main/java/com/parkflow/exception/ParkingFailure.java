package com.parkflow.exception;

public enum ParkingFailure {
    LOT_NOT_FOUND,
    SESSION_NOT_FOUND,
    VEHICLE_ALREADY_PARKED,
    SESSION_ALREADY_CLOSED,
    LOT_FULL,
    FLOOR_NOT_FOUND,
    PLATE_NUMBER_INVALID
}
