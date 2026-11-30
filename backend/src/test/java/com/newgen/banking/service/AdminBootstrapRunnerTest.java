package com.newgen.banking.service;

import com.newgen.banking.model.AppUser;
import com.newgen.banking.repository.AppUserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

    @Mock
    private AppUserRepository appUserRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    @Test
    @DisplayName("1. Provisions initial ADMIN with BCrypt hash when none exists and env vars are configured")
    void testProvisionsInitialAdminWhenMissing() {
        when(appUserRepository.existsByRole("ADMIN")).thenReturn(false);
        when(appUserRepository.existsByEmailIgnoreCase("admin@newgenbank.local")).thenReturn(false);
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> {
            AppUser u = inv.getArgument(0);
            u.setId(1L);
            return u;
        });

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                appUserRepository, passwordEncoder, "  ADMIN@NewGenBank.Local ", "BootPass@123");
        runner.bootstrapIfNeeded();

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(appUserRepository).save(captor.capture());
        AppUser saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("admin@newgenbank.local");
        assertThat(saved.getRole()).isEqualTo("ADMIN");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getCustomer()).isNull();
        assertThat(saved.getPasswordHash()).isNotEqualTo("BootPass@123");
        assertThat(passwordEncoder.matches("BootPass@123", saved.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("2. Prevents duplicate ADMIN creation when an ADMIN already exists")
    void testSkipsWhenAdminAlreadyExists() {
        when(appUserRepository.existsByRole("ADMIN")).thenReturn(true);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                appUserRepository, passwordEncoder, "admin@newgenbank.local", "BootPass@123");
        runner.bootstrapIfNeeded();

        verify(appUserRepository, never()).save(any());
    }

    @Test
    @DisplayName("3. Skips startup provisioning safely when bootstrap credentials are blank")
    void testSkipsWhenCredentialsBlank() {
        when(appUserRepository.existsByRole("ADMIN")).thenReturn(false);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                appUserRepository, passwordEncoder, "", "");
        runner.bootstrapIfNeeded();

        verify(appUserRepository, never()).save(any());
    }

    @Test
    @DisplayName("4. Handles concurrent bootstrap DataIntegrityViolationException safely")
    void testHandlesConcurrentBootstrapGracefully() {
        when(appUserRepository.existsByRole("ADMIN")).thenReturn(false);
        when(appUserRepository.existsByEmailIgnoreCase("admin@newgenbank.local")).thenReturn(false);
        when(appUserRepository.save(any(AppUser.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate admin"));

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                appUserRepository, passwordEncoder, "admin@newgenbank.local", "BootPass@123");

        assertThatCode(runner::bootstrapIfNeeded).doesNotThrowAnyException();
    }
}
