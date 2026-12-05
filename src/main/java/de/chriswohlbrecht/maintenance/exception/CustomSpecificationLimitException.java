package de.chriswohlbrecht.maintenance.exception;

/** The vehicle already has the maximum number of active own target values (409, Epic #192). */
public class CustomSpecificationLimitException extends RuntimeException {

    public static final String CODE = "CUSTOM_SPECIFICATION_LIMIT";

    public CustomSpecificationLimitException(String message) {
        super(message);
    }
}
