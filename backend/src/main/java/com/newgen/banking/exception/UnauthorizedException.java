package com.newgen.banking.exception;

/**
 * Thrown when authentication fails due to invalid credentials, locked account, or missing auth context.
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
