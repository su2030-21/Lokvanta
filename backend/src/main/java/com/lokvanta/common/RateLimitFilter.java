package com.lokvanta.common;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.HexFormat;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    // Bounded and self-expiring: an attacker spraying IPs can only evict idle entries, never reset active limits.
    // shortcut: per-instance; use a shared store (Redis/JDBC) before running 2+ instances.
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
        .maximumSize(100_000)
        .expireAfterAccess(Duration.ofMinutes(10))
        .build();

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        int limitPerMin = resolveLimit(path, req.getMethod());
        if (limitPerMin <= 0) {
            chain.doFilter(req, res);
            return;
        }

        String key = clientKey(req.getRemoteAddr()) + ":" + bucketGroup(path);
        Bucket bucket = buckets.get(key, k ->
            Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(limitPerMin).refillGreedy(limitPerMin, Duration.ofMinutes(1)).build())
                .build()
        );

        if (bucket.tryConsume(1)) {
            chain.doFilter(req, res);
        } else {
            res.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            res.setHeader("Retry-After", "60");
            res.setContentType("application/json");
            res.getWriter().write("{\"message\":\"Rate limit exceeded. Please wait 60 seconds.\"}");
        }
    }

    /** IPv6 clients are limited per /64 (one household/ISP prefix), otherwise rotating addresses dodges the limit. */
    static String clientKey(String addr) {
        if (addr == null || addr.indexOf(':') < 0) return String.valueOf(addr);
        try {
            byte[] b = InetAddress.getByName(addr).getAddress();
            if (b.length == 16) return HexFormat.of().formatHex(b, 0, 8) + "/64";
        } catch (UnknownHostException ignored) {
            // fall through to the raw address
        }
        return addr;
    }

    private int resolveLimit(String path, String method) {
        // Generous per IP because Indian mobile carriers share one IP across many users (CGNAT);
        // brute force is stopped by the per-email limit and account lockout in AuthController.
        if (path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/register") || path.startsWith("/api/v1/auth/otp")) {
            return 30;
        }
        if (path.startsWith("/api/v1/public/track")) {
            return 30;
        }
        if (path.endsWith("/export.csv")) {
            return 10;
        }
        if (path.equals("/api/v1/complaints") && "POST".equalsIgnoreCase(method)) {
            return 10;
        }
        if (path.equals("/api/v1/complaints/suggest-department")) {
            return 20;
        }
        if (path.equals("/api/v1/chat/messages") || path.equals("/api/v1/knowledge/search")) {
            return 30;
        }
        return 0;
    }

    private String bucketGroup(String path) {
        if (path.equals("/api/v1/complaints/suggest-department")) return "suggest";
        if (path.endsWith("/export.csv")) return "export";
        if (path.startsWith("/api/v1/auth")) return "auth";
        if (path.startsWith("/api/v1/public/track")) return "track";
        if (path.equals("/api/v1/chat/messages") || path.equals("/api/v1/knowledge/search")) return "chat";
        return "submit";
    }
}
