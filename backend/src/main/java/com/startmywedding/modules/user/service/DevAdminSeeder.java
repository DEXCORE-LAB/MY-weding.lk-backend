package com.startmywedding.modules.user.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.startmywedding.common.security.Role;

/**
 * Dev only: creates an ADMIN from ADMIN_EMAIL / ADMIN_PASSWORD in .env, once.
 * Admins can't register, and passwords never go into migrations.
 */
@Component
@Profile("dev")
public class DevAdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevAdminSeeder.class);

    private final UserService userService;
    private final String adminEmail;
    private final String adminPassword;

    public DevAdminSeeder(UserService userService,
            @Value("${app.admin.email:}") String adminEmail,
            @Value("${app.admin.password:}") String adminPassword) {
        this.userService = userService;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (adminEmail.isBlank() || adminPassword.isBlank()) {
            log.info("No ADMIN_EMAIL/ADMIN_PASSWORD in .env, dev admin not created");
            return;
        }
        if (adminPassword.length() < 8) {
            log.warn("ADMIN_PASSWORD is shorter than 8 characters, dev admin not created");
            return;
        }
        if (userService.existsByEmail(adminEmail)) {
            // Admins made before SMW-51 start unverified, so fix them here too
            userService.findAccountByEmail(adminEmail).ifPresent(admin -> {
                userService.markEmailVerified(admin.id());
                // Ids only in logs, never the email
                log.info("Dev admin user {} already exists", admin.id());
            });
            return;
        }
        Long adminId = userService.createUser(adminEmail, adminPassword, "Dev Admin", null, Role.ADMIN).id();
        userService.markEmailVerified(adminId);
        log.info("Created dev admin user {}", adminId);
    }
}
