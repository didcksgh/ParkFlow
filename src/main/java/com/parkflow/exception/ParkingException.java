package com.parkflow.exception;

public class ParkingException extends RuntimeException{
    private final ParkingFailure failure;
    
    public ParkingException(ParkingFailure failure, String message) {
        super(message);
        this.failure = failure;
    }

    public ParkingFailure getFailure() {
        return failure;
    }
    
}
    