package com.parkflow.api.exception;

public class ParkingApiException extends Exception{
    private final int statusCode;
    private final String errorCode;

    public ParkingApiException(int statusCode, String errorCode, String message) {
        super(message);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
