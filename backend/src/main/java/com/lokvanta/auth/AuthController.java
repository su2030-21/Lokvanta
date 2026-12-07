package com.lokvanta.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.lokvanta.common.AuditService;
import com.lokvanta.common.LokvantaPrincipal;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    /** BCrypt only uses the first 72 bytes of a password; longer input would be silently truncated. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final SessionRevoker sessions;
    private final AccountTokens tokens;
    private final String publicUrl;
    private final String dummyHash;
    // 5 login attempts per minute per email, on top of the per-IP limit and the account lockout.
    private final Cache<String, Bucket> emailBuckets = Caffeine.newBuilder()
        .maximumSize(100_000)
        .expireAfterAccess(Duration.ofMinutes(10))
        .build();

    public AuthController(JdbcClient jdbc, PasswordEncoder encoder, AuditService audit, SessionRevoker sessions,
                          AccountTokens tokens, @org.springframework.beans.factory.annotation.Value("${lokvanta.public-url}") String publicUrl) {
        this.tokens = tokens;
        this.publicUrl = publicUrl;
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.audit = audit;
        this.sessions = sessions;
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    public record RegisterReq(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Email String email,
        @jakarta.validation.constraints.Pattern(regexp = "^\\+?[0-9 ]{10,16}$", message = "invalid phone number") String phone,
        @NotBlank @Size(min = 12, max = 72) String password,
        @AssertTrue(message = "DPDP consent is required") boolean dpdpConsent
    ) {}

    public record LoginReq(@NotBlank @Email String email, @NotBlank @Size(max = 200) String password) {}

    public record ChangePasswordReq(
        @NotBlank @Size(max = 200) String currentPassword,
        @NotBlank @Size(min = 12, max = 72) String newPassword
    ) {}

    static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterReq req) {
        if (tooLong(req.password())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at most 72 bytes");
        }
        try {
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

            audit.log(id, "USER_REGISTERED", "USER", String.valueOf(id), Map.of("role", "CITIZEN"));
            sendLink(id, req.email().trim().toLowerCase(), "VERIFY", 24 * 60, "verify-email",
                "Verify your Lokvanta email", "Confirm your email so we can send you complaint updates:");
            return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("userId", String.valueOf(id), "name", req.name().trim(), "role", "CITIZEN"));
        } catch (DuplicateKeyException ex) {
            // shortcut: still tells a caller the email/phone exists; becomes a generic 202 once email verification can mail the owner.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email or phone number is already registered");
        }
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginReq req, HttpServletRequest httpReq) {
        String email = req.email().trim().toLowerCase();
        String ip = httpReq.getRemoteAddr();

        Bucket bucket = emailBuckets.get(email, k -> Bucket.builder()
            .addLimit(Bandwidth.builder().capacity(5).refillGreedy(5, Duration.ofMinutes(1)).build())
            .build());
        if (!bucket.tryConsume(1)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", "60")
                .body(Map.of("message", "Too many sign-in attempts. Please wait a minute."));
        }

        var row = jdbc.sql("""
            SELECT id, name, email, password_hash, role, department_id, active, locked_until, must_change_password
            FROM users WHERE lower(email) = :email
            """)
            .param("email", email)
            .query((rs, n) -> new UserRow(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("role"),
                rs.getObject("department_id", Long.class),
                rs.getBoolean("active"),
                rs.getTimestamp("locked_until") == null ? null : rs.getTimestamp("locked_until").toInstant(),
                rs.getBoolean("must_change_password")
            ))
            .optional()
            .orElse(null);

        // Exactly one bcrypt comparison on every path (real or dummy hash) BEFORE any account-state check,
        // so unknown, inactive, locked and wrong-password responses are indistinguishable in body and timing.
        boolean tooLong = tooLong(req.password());
        boolean passwordOk = encoder.matches(tooLong ? "x" : req.password(), row == null ? dummyHash : row.passwordHash()) && !tooLong;

        if (row == null) {
            audit.log(null, "LOGIN_FAILED_UNKNOWN", "USER", sha256(email), Map.of("ip", ip));
            throw invalid();
        }
        boolean locked = row.lockedUntil() != null && row.lockedUntil().isAfter(Instant.now());
        if (locked) {
            audit.log(row.id(), "LOGIN_LOCKED", "USER", String.valueOf(row.id()), Map.of("ip", ip));
            throw invalid();
        }
        if (!row.active()) {
            audit.log(row.id(), "LOGIN_INACTIVE", "USER", String.valueOf(row.id()), Map.of("ip", ip));
            throw invalid();
        }
        if (!passwordOk) {
            // Atomic counter: parallel guesses can't dodge the limit. An expired lock restarts the count at 1.
            Boolean lockedNow = jdbc.sql("""
                UPDATE users SET
                  failed_attempts = CASE WHEN locked_until IS NOT NULL AND locked_until <= now() THEN 1 ELSE failed_attempts + 1 END,
                  locked_until = CASE WHEN (CASE WHEN locked_until IS NOT NULL AND locked_until <= now() THEN 1 ELSE failed_attempts + 1 END) >= 5
                                      THEN now() + interval '15 minutes' ELSE NULL END
                WHERE id = :id
                RETURNING locked_until IS NOT NULL
                """)
                .param("id", row.id())
                .query(Boolean.class)
                .single();
            audit.log(row.id(), "LOGIN_FAILED", "USER", String.valueOf(row.id()), Map.of("ip", ip, "lockedNow", Boolean.TRUE.equals(lockedNow)));
            throw invalid();
        }

        jdbc.sql("UPDATE users SET failed_attempts = 0, locked_until = NULL WHERE id = :id")
            .param("id", row.id())
            .update();

        LokvantaPrincipal principal = new LokvantaPrincipal(row.id(), row.email(), row.name(), row.role(), row.departmentId());
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(ctx);
        HttpSession old = httpReq.getSession(false);
        if (old != null) old.invalidate(); // new session ID on login: prevents session fixation
        HttpSession session = httpReq.getSession(true);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, ctx);

        audit.log(row.id(), "LOGIN_OK", "USER", String.valueOf(row.id()), Map.of("ip", ip));
        var body = new LinkedHashMap<String, Object>();
        body.put("userId", String.valueOf(row.id()));
        body.put("name", row.name());
        body.put("role", row.role());
        body.put("mustChangePassword", row.mustChangePassword());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(org.springframework.security.web.csrf.CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @PostMapping("/logout")
    public Map<String, Boolean> logout(HttpServletRequest req, @AuthenticationPrincipal LokvantaPrincipal me) {
        HttpSession session = req.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        if (me != null) {
            sessions.closeStreams(me.id());
            audit.log(me.id(), "LOGOUT", "USER", String.valueOf(me.id()), Map.of("ip", req.getRemoteAddr()));
        }
        return Map.of("ok", true);
    }

    /** Also clears must_change_password. Revokes every session (including this one): the user signs in again. */
    @PostMapping("/change-password")
    public Map<String, Boolean> changePassword(@Valid @RequestBody ChangePasswordReq req, @AuthenticationPrincipal LokvantaPrincipal me) {
        if (me == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in");
        if (tooLong(req.newPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at most 72 bytes");
        }
        String hash = jdbc.sql("SELECT password_hash FROM users WHERE id = :id").param("id", me.id()).query(String.class).single();
        if (tooLong(req.currentPassword()) || !encoder.matches(req.currentPassword(), hash)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Current password is incorrect");
        }
        jdbc.sql("UPDATE users SET password_hash = :h, must_change_password = FALSE, failed_attempts = 0, locked_until = NULL WHERE id = :id")
            .param("h", encoder.encode(req.newPassword()))
            .param("id", me.id())
            .update();
        audit.log(me.id(), "PASSWORD_CHANGED", "USER", String.valueOf(me.id()), Map.of());
        sessions.revoke(me.email(), me.id());
        return Map.of("ok", true);
    }

    public record ForgotReq(@NotBlank @Email String email) {}
    public record ResetReq(@NotBlank @Size(max = 100) String token, @NotBlank @Size(min = 12, max = 72) String newPassword) {}
    public record VerifyReq(@NotBlank @Size(max = 100) String token) {}

    /** Always the same answer, so the endpoint cannot be used to find out who has an account. */
    @PostMapping("/forgot-password")
    public Map<String, Boolean> forgotPassword(@Valid @RequestBody ForgotReq req) {
        String email = req.email().trim().toLowerCase();
        jdbc.sql("SELECT id FROM users WHERE lower(email) = :e AND active = TRUE").param("e", email).query(Long.class).optional()
            .ifPresent(id -> {
                sendLink(id, email, "RESET", 30, "reset-password", "Reset your Lokvanta password",
                    "Use this link within 30 minutes to choose a new password. If you did not ask for this, ignore this email:");
                audit.log(id, "PASSWORD_RESET_REQUESTED", "USER", String.valueOf(id), Map.of());
            });
        return Map.of("ok", true);
    }

    /** Single-use token; on success every session is revoked and the lockout cleared. Reading the mail proves the address, so it is marked verified. */
    @PostMapping("/reset-password")
    public Map<String, Boolean> resetPassword(@Valid @RequestBody ResetReq req) {
        if (tooLong(req.newPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at most 72 bytes");
        }
        Long userId = tokens.consume(req.token(), "RESET")
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "This link is invalid or has expired"));
        String email = jdbc.sql("""
            UPDATE users SET password_hash = :h, must_change_password = FALSE, failed_attempts = 0, locked_until = NULL, email_verified = TRUE
            WHERE id = :id RETURNING email
            """)
            .param("h", encoder.encode(req.newPassword())).param("id", userId).query(String.class).single();
        audit.log(userId, "PASSWORD_RESET_DONE", "USER", String.valueOf(userId), Map.of());
        sessions.revoke(email, userId);
        return Map.of("ok", true);
    }

    @PostMapping("/verify-email")
    public Map<String, Boolean> verifyEmail(@Valid @RequestBody VerifyReq req) {
        Long userId = tokens.consume(req.token(), "VERIFY")
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "This link is invalid or has expired"));
        jdbc.sql("UPDATE users SET email_verified = TRUE WHERE id = :id").param("id", userId).update();
        audit.log(userId, "EMAIL_VERIFIED", "USER", String.valueOf(userId), Map.of());
        return Map.of("ok", true);
    }

    private void sendLink(long userId, String email, String purpose, int ttlMinutes, String page, String subject, String intro) {
        String link = publicUrl + "/" + page + "?token=" + tokens.issue(userId, purpose, ttlMinutes);
        jdbc.sql("INSERT INTO notification_outbox (recipient_email, subject, body) VALUES (:to, :s, :b)")
            .param("to", email).param("s", subject).param("b", intro + "\n\n" + link).update();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    }

    /** Unknown-email attempts are logged by hash so the audit trail holds no probed addresses. */
    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record UserRow(Long id, String name, String email, String passwordHash, String role, Long departmentId, boolean active, Instant lockedUntil, boolean mustChangePassword) {}
}
