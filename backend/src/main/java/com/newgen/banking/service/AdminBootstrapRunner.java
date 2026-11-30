package com.newgen.banking.service;

import com.newgen.banking.model.AppUser;
import com.newgen.banking.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Safely provisions the initial ADMIN user from environment variables if no ADMIN exists yet.
 */
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final String bootstrapEmail;
    private final String bootstrapPassword;

    public AdminBootstrapRunner(
            AppUserRepository appUserRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.bootstrap.email:}") String bootstrapEmail,
            @Value("${app.admin.bootstrap.password:}") String bootstrapPassword) {
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.bootstrapEmail = bootstrapEmail;
        this.bootstrapPassword = bootstrapPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        bootstrapIfNeeded();
    }

    public void bootstrapIfNeeded() {
        if (appUserRepository.existsByRole("ADMIN")) {
            return;
        }

        if (bootstrapEmail == null || bootstrapEmail.isBlank()
                || bootstrapPassword == null || bootstrapPassword.isBlank()) {
            log.warn("Admin bootstrap credentials not configured; skipping initial admin provisioning");
            return;
        }

        String normalizedEmail = AppUser.normalizeEmail(bootstrapEmail);
        if (appUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            log.warn("Cannot bootstrap ADMIN because an account with the configured email already exists");
            return;
        }

        AppUser admin = new AppUser(normalizedEmail, "ADMIN", null, "ACTIVE");
        admin.setPasswordHash(passwordEncoder.encode(bootstrapPassword));

        try {
            AppUser saved = appUserRepository.save(admin);
            log.info("Provisioned initial ADMIN account userId={}", saved.getId());
        } catch (DataIntegrityViolationException ex) {
            log.info("Initial ADMIN account already provisioned concurrently");
        }
    }
}
