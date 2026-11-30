package com.newgen.banking.exception;

/**
 * Thrown when a concurrent transaction operation exceeds the bounded execution timeout.
 */
public class TransactionTimeoutException extends RuntimeException {

    public TransactionTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
