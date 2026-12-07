package com.lokvanta.auth;

import com.lokvanta.common.AuditService;
import com.lokvanta.common.LokvantaPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private static final SecureRandom RNG = new SecureRandom();
    private static final String PW_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final SessionRevoker sessions;

    public AdminController(JdbcClient jdbc, PasswordEncoder encoder, AuditService audit, SessionRevoker sessions) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.audit = audit;
        this.sessions = sessions;
    }

    public record CreateStaffReq(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Email String email,
        @NotBlank @Pattern(regexp = "OFFICER|SUPERVISOR|ADMIN") String role,
        Long departmentId
    ) {}

    public record ActiveReq(@NotNull Boolean active) {}

    public record RoleReq(@NotBlank @Pattern(regexp = "OFFICER|SUPERVISOR|ADMIN") String role, Long departmentId) {}

    /**
     * The admin never chooses a staff password: a random temporary one is generated, shown once, and must be changed at first login.
     * shortcut: a real invite-by-email link needs the email sender (outbox is write-only today).
     */
    @PostMapping("/users")
    public ResponseEntity<Map<String, Object>> createStaff(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @Valid @RequestBody CreateStaffReq req
    ) {
        requireDepartment(req.role(), req.departmentId());
        String temp = tempPassword();
        try {
            Long id = jdbc.sql("""
                INSERT INTO users (name, email, password_hash, role, department_id, email_verified, must_change_password)
                VALUES (:name, :email, :hash, :role, :dept, TRUE, TRUE) RETURNING id
                """)
                .param("name", req.name().trim())
                .param("email", req.email().trim().toLowerCase())
                .param("hash", encoder.encode(temp))
                .param("role", req.role())
                .param("dept", req.departmentId())
                .query(Long.class)
                .single();
            audit.log(me.id(), "STAFF_CREATED", "USER", String.valueOf(id), Map.of("role", req.role()));
            return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("userId", String.valueOf(id), "role", req.role(), "temporaryPassword", temp));
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown department");
        }
    }

    @PatchMapping("/users/{id}/active")
    public Map<String, Object> setActive(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable Long id,
        @Valid @RequestBody ActiveReq req
    ) {
        if (me.id().equals(id) && !req.active()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot deactivate your own account");
        }
        String email = emailOf(id);
        jdbc.sql("UPDATE users SET active = :a WHERE id = :id").param("a", req.active()).param("id", id).update();
        if (!req.active()) sessions.revoke(email, id);
        audit.log(me.id(), req.active() ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", String.valueOf(id), Map.of());
        return Map.of("userId", String.valueOf(id), "active", req.active());
    }

    @PatchMapping("/users/{id}/role")
    public Map<String, Object> setRole(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable Long id,
        @Valid @RequestBody RoleReq req
    ) {
        if (me.id().equals(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot change your own role");
        }
        requireDepartment(req.role(), req.departmentId());
        String email = emailOf(id);
        try {
            jdbc.sql("UPDATE users SET role = :r, department_id = :d WHERE id = :id")
                .param("r", req.role()).param("d", req.departmentId()).param("id", id).update();
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown department");
        }
        sessions.revoke(email, id); // the old role is baked into live sessions
        audit.log(me.id(), "USER_ROLE_CHANGED", "USER", String.valueOf(id), Map.of("role", req.role()));
        return Map.of("userId", String.valueOf(id), "role", req.role());
    }

    @PostMapping("/users/{id}/reset-password")
    public Map<String, Object> resetPassword(@AuthenticationPrincipal LokvantaPrincipal me, @PathVariable Long id) {
        String email = emailOf(id);
        String temp = tempPassword();
        jdbc.sql("UPDATE users SET password_hash = :h, must_change_password = TRUE, failed_attempts = 0, locked_until = NULL WHERE id = :id")
            .param("h", encoder.encode(temp)).param("id", id).update();
        sessions.revoke(email, id);
        audit.log(me.id(), "PASSWORD_RESET", "USER", String.valueOf(id), Map.of());
        return Map.of("userId", String.valueOf(id), "temporaryPassword", temp);
    }

    private void requireDepartment(String role, Long departmentId) {
        if ("ADMIN".equals(role)) return;
        if (departmentId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "departmentId is required for OFFICER and SUPERVISOR");
        }
        Integer found = jdbc.sql("SELECT COUNT(*) FROM departments WHERE id = :d").param("d", departmentId).query(Integer.class).single();
        if (found == null || found == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown department");
    }

    private String emailOf(Long id) {
        return jdbc.sql("SELECT email FROM users WHERE id = :id").param("id", id).query(String.class).optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private static String tempPassword() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) sb.append(PW_ALPHABET.charAt(RNG.nextInt(PW_ALPHABET.length())));
        return sb.toString();
    }
}
