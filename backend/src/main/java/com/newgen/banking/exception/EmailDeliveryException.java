package com.newgen.banking.exception;

/**
 * Thrown when an outbound transactional email fails to be accepted by the SMTP provider.
 */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
