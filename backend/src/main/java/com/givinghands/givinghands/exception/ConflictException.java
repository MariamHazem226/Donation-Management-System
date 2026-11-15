package com.givinghands.givinghands.exception;

/**
 * Thrown when a request conflicts with existing data (for example a duplicate
 * volunteer application). Mapped to HTTP 409.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
