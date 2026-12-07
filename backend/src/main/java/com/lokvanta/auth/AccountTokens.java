package com.lokvanta.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Single-use tokens for password reset and email verification. Only a hash is stored, so a DB leak cannot be replayed. */
@Service
public class AccountTokens {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcClient jdbc;

    public AccountTokens(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Invalidates earlier unused tokens of the same purpose, then returns the new raw token (email it, never store it). */
    public String issue(long userId, String purpose, int ttlMinutes) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("UPDATE account_tokens SET used_at = now() WHERE user_id = :u AND purpose = :p AND used_at IS NULL")
            .param("u", userId).param("p", purpose).update();
        jdbc.sql("""
            INSERT INTO account_tokens (user_id, purpose, token_hash, expires_at)
            VALUES (:u, :p, :h, now() + make_interval(mins => :ttl))
            """)
            .param("u", userId).param("p", purpose).param("h", hash(raw)).param("ttl", ttlMinutes).update();
        return raw;
    }

    /** Atomically marks the token used; a second call with the same token returns empty. */
    public Optional<Long> consume(String raw, String purpose) {
        return jdbc.sql("""
            UPDATE account_tokens SET used_at = now()
            WHERE token_hash = :h AND purpose = :p AND used_at IS NULL AND expires_at > now()
            RETURNING user_id
            """)
            .param("h", hash(raw)).param("p", purpose)
            .query(Long.class).optional();
    }

    private static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
