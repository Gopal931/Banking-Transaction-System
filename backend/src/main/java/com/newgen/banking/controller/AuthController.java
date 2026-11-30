package com.newgen.banking.controller;

import com.newgen.banking.dto.ActivateAccountRequest;
import com.newgen.banking.dto.ActivationValidationResponse;
import com.newgen.banking.dto.AuthResponse;
import com.newgen.banking.dto.AuthenticatedUserResponse;
import com.newgen.banking.dto.LoginRequest;
import com.newgen.banking.security.AuthenticatedUserPrincipal;
import com.newgen.banking.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * REST Controller for Admin/Customer login, activation, current user, and logout endpoints.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/admin/login")
    public ResponseEntity<AuthResponse> adminLogin(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.adminLogin(request));
    }

    @PostMapping("/customer/login")
    public ResponseEntity<AuthResponse> customerLogin(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.customerLogin(request));
    }

    @GetMapping("/activation/validate")
    public ResponseEntity<ActivationValidationResponse> validateActivationToken(
            @RequestParam("token") String token) {
        return ResponseEntity.ok(authService.validateActivationToken(token));
    }

    @PostMapping("/activate")
    public ResponseEntity<Map<String, String>> activateAccount(
            @Valid @RequestBody ActivateAccountRequest request) {
        authService.activateAccount(request);
        return ResponseEntity.ok(Map.of(
                "status", "ACTIVE",
                "message", "Account activated successfully"
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthenticatedUserResponse> getCurrentUser(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(authService.getCurrentUser(principal));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader) {
        authService.logout(authorizationHeader);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }
}
