package com.newgen.banking.controller;

import com.newgen.banking.dto.ActivationInvitationResponse;
import com.newgen.banking.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only REST Controller for initiating customer online-banking activation invitations.
 */
@RestController
@RequestMapping("/api/admin/customers")
public class AdminActivationController {

    private final AuthService authService;

    public AdminActivationController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/{customerId}/activation")
    public ResponseEntity<ActivationInvitationResponse> createActivationInvitation(
            @PathVariable Long customerId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.createActivationInvitation(customerId));
    }
}
