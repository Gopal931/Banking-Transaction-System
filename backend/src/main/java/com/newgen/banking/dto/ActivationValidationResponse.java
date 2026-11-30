package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActivationValidationResponse(
        boolean valid,
        String email,
        OffsetDateTime expiresAt
) {
}
