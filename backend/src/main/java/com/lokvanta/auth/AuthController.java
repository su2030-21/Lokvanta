package com.lokvanta.auth;

import com.lokvanta.common.AuditService;
import com.lokvanta.common.LokvantaPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final AuditService audit;

    public AuthController(JdbcClient jdbc, PasswordEncoder encoder, AuditService audit) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.audit = audit;
    }

    public record RegisterReq(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Email String email,
        String phone,
        @NotBlank @Size(min = 10, max = 100) String password,
        @AssertTrue(message = "DPDP consent is required") boolean dpdpConsent
    ) {}

    public record LoginReq(@NotBlank @Email String email, @NotBlank String password) {}

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterReq req) {
        Integer existing = jdbc.sql("SELECT COUNT(*) FROM users WHERE lower(email) = lower(:email)")
            .param("email", req.email().trim())
            .query(Integer.class)
            .single();
        if (existing != null && existing > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        Long id = jdbc.sql("""
            INSERT INTO users (name, email, phone, password_hash, role, dpdp_consent_at)
            VALUES (:name, :email, :phone, :hash, 'CITIZEN', now())
            RETURNING id
            """)
            .param("name", req.name().trim())
            .param("email", req.email().trim().toLowerCase())
            .param("phone", req.phone())
            .param("hash", encoder.encode(req.password()))
            .query(Long.class)
            .single();

        audit.log(id, "USER_REGISTERED", "USER", String.valueOf(id), "{\"role\":\"CITIZEN\"}");
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(Map.of("userId", String.valueOf(id), "name", req.name().trim(), "role", "CITIZEN", "verificationRequired", true));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginReq req, HttpServletRequest httpReq) {
        var row = jdbc.sql("""
            SELECT id, name, email, password_hash, role, department_id, active, failed_attempts, locked_until
            FROM users WHERE lower(email) = lower(:email)
            """)
            .param("email", req.email().trim())
            .query((rs, n) -> new UserRow(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("role"),
                rs.getObject("department_id", Long.class),
                rs.getBoolean("active"),
                rs.getInt("failed_attempts"),
                rs.getTimestamp("locked_until") == null ? null : rs.getTimestamp("locked_until").toInstant()
            ))
            .optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        if (!row.active()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is deactivated");
        }
        if (row.lockedUntil() != null && row.lockedUntil().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "Account temporarily locked. Try again later.");
        }

        if (!encoder.matches(req.password(), row.passwordHash())) {
            int fails = row.failedAttempts() + 1;
            Instant lockUntil = fails >= 5 ? Instant.now().plus(15, ChronoUnit.MINUTES) : null;
            jdbc.sql("UPDATE users SET failed_attempts = :f, locked_until = :l WHERE id = :id")
                .param("f", fails)
                .param("l", lockUntil == null ? null : java.sql.Timestamp.from(lockUntil))
                .param("id", row.id())
                .update();
            audit.log(row.id(), "LOGIN_FAILED", "USER", String.valueOf(row.id()), "{}");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        jdbc.sql("UPDATE users SET failed_attempts = 0, locked_until = NULL WHERE id = :id")
            .param("id", row.id())
            .update();

        LokvantaPrincipal principal = new LokvantaPrincipal(row.id(), row.email(), row.name(), row.role(), row.departmentId());
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(ctx);
        HttpSession session = httpReq.getSession(true);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, ctx);

        return Map.of("userId", String.valueOf(row.id()), "name", row.name(), "role", row.role());
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(org.springframework.security.web.csrf.CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @PostMapping("/logout")
    public Map<String, Boolean> logout(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return Map.of("ok", true);
    }

    private record UserRow(Long id, String name, String email, String passwordHash, String role, Long departmentId, boolean active, int failedAttempts, Instant lockedUntil) {}
}
