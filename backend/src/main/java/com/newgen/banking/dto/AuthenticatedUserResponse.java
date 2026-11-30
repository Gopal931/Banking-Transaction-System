package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthenticatedUserResponse(
        Long userId,
        Long customerId,
        String email,
        String firstName,
        String lastName,
        String role,
        Integer accountCount
) {
}
