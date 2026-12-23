package com.parkflow.api.exception;

import org.hibernate.dialect.lock.PessimisticEntityLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import com.parkflow.api.dto.ErrorResponse;
import com.parkflow.exception.ParkingException;
import com.parkflow.exception.ParkingFailure;

import jakarta.persistence.LockTimeoutException;

@RestControllerAdvice 
public class GlobalExceptionHandler {
    private static final Logger log = 
        LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ParkingException.class)
    public ResponseEntity<ErrorResponse> handleParkingException(ParkingException exception) {
        ParkingFailure failure = exception.getFailure();

        HttpStatus status = switch(failure) {
            case LOT_NOT_FOUND, SESSION_NOT_FOUND, FLOOR_NOT_FOUND
                -> HttpStatus.NOT_FOUND;
            
            case VEHICLE_ALREADY_PARKED, LOT_FULL, SESSION_ALREADY_CLOSED
                -> HttpStatus.CONFLICT;
            
            case PLATE_NUMBER_INVALID
                -> HttpStatus.BAD_REQUEST;
        };

        String errCode = switch(failure) {
            case LOT_NOT_FOUND -> "PARKING_LOT_NOT_FOUND";
            case SESSION_NOT_FOUND -> "PARKING_SESSION_NOT_FOUND";
            case VEHICLE_ALREADY_PARKED -> "VEHICLE_ALREADY_PARKED";
            case LOT_FULL -> "PARKING_LOT_FULL";
            case SESSION_ALREADY_CLOSED -> "PARKING_SESSION_ALREADY_EXITED";
            case FLOOR_NOT_FOUND -> "PARKING_FLOOR_NOT_FOUND";
            case PLATE_NUMBER_INVALID -> "PLATE_NUMBER_INVALID";

        };

        ErrorResponse response = new ErrorResponse(
            errCode,
            exception.getMessage()
        );

        return ResponseEntity.status(status).body(response);
    }
    
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequestBody(
        MethodArgumentNotValidException exception
    ) {
        return ResponseEntity.badRequest().body(
            new ErrorResponse(
                "PLATE_NUMBER_INVALID",
                "Invalid plate number"
            )
        );
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(
        MissingServletRequestParameterException exception
    ) {
        return ResponseEntity.badRequest().body(
            new ErrorResponse(
                "PLATE_NUMBER_INVALID",
                "Missing required plate_number parameter"
            )
        );
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequestParameter(
        HandlerMethodValidationException exception
    ) {
        return ResponseEntity.badRequest().body(
            new ErrorResponse(
                "PLATE_NUMBER_INVALID",
                "Invalid plate number"
            )
        );
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalStateException(
        IllegalStateException exception
    ) {
        log.error(
            "Unexpected internal state error",
            exception
        );
        return ResponseEntity.internalServerError().body(
            new ErrorResponse(
                "INTERNAL_SERVER_ERROR",
                "An unexpected internal server error occurred"
            )
        );
    }

    @ExceptionHandler({
        PessimisticLockingFailureException.class,
        PessimisticEntityLockException.class,
        LockTimeoutException.class
    })
    public ResponseEntity<ErrorResponse> handleConcurrencyFailure(
        RuntimeException exception
    ) {
        log.warn("Database locking operation failed", exception);

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
            new ErrorResponse(
                "PARKING_LOT_BUSY",
                "Parking lot is temporarily busy. Check the current state before retrying."
            )
        );
    }
}