package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActivationInvitationResponse(
        Long customerId,
        String email,
        String status,
        OffsetDateTime expiresAt,
        boolean emailSent,
        String message,
        String activationToken,
        String activationPath
) {
}
