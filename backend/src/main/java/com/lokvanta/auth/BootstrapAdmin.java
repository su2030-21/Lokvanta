package com.lokvanta.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the first ADMIN from env vars when none exists, so staff accounts can be created via /api/v1/admin/users.
 * Remove BOOTSTRAP_ADMIN_PASSWORD from the environment after the first boot; the account is flagged must_change_password.
 */
@Component
public class BootstrapAdmin implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public BootstrapAdmin(
        JdbcClient jdbc,
        PasswordEncoder encoder,
        @Value("${lokvanta.bootstrap-admin-email:}") String email,
        @Value("${lokvanta.bootstrap-admin-password:}") String password
    ) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) return;
        if (password.length() < 12) {
            log.warn("BOOTSTRAP_ADMIN_PASSWORD must be at least 12 characters; admin not created");
            return;
        }
        // ON CONFLICT: a pre-registered address or a second instance booting at the same time must not crash startup.
        int created = jdbc.sql("""
            INSERT INTO users (name, email, password_hash, role, email_verified, must_change_password)
            SELECT 'Administrator', lower(:email), :hash, 'ADMIN', TRUE, TRUE
            WHERE NOT EXISTS (SELECT 1 FROM users WHERE role = 'ADMIN')
            ON CONFLICT DO NOTHING
            """)
            .param("email", email.trim())
            .param("hash", encoder.encode(password))
            .update();
        if (created > 0) {
            log.info("Bootstrap admin created; remove BOOTSTRAP_ADMIN_PASSWORD from the environment");
        } else {
            Integer admins = jdbc.sql("SELECT COUNT(*) FROM users WHERE role = 'ADMIN'").query(Integer.class).single();
            if (admins != null && admins == 0) {
                log.warn("No ADMIN exists and the bootstrap admin was not created: the configured email is already taken by another account");
            }
        }
    }
}
