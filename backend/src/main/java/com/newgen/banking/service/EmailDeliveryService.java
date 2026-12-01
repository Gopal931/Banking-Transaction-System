package com.newgen.banking.service;

import java.time.OffsetDateTime;

/**
 * Sends transactional customer activation emails.
 */
public interface EmailDeliveryService {

    void sendActivationEmail(
            String recipientEmail,
            String customerName,
            String activationUrl,
            OffsetDateTime expiresAt
    );
}
