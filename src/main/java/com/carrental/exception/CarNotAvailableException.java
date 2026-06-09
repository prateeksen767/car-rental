package com.carrental.exception;

import com.carrental.enums.CarType;

/**
 * Thrown when no cars of the requested type are available in the requested window.
 * Using a checked-style RuntimeException so callers are forced to handle it
 * at the controller/service boundary via @ExceptionHandler.
 */
public class CarNotAvailableException extends RuntimeException {

    private final CarType carType;

    public CarNotAvailableException(CarType carType) {
        super(String.format("No %s available for the requested period.", carType));
        this.carType = carType;
    }

    public CarType getCarType() {
        return carType;
    }
}
