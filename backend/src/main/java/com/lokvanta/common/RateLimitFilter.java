package com.lokvanta.common;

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
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        int limitPerMin = resolveLimit(path, req.getMethod());
        if (limitPerMin <= 0) {
            chain.doFilter(req, res);
            return;
        }

        String key = req.getRemoteAddr() + ":" + bucketGroup(path);
        Bucket bucket = buckets.computeIfAbsent(key, k ->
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

    private int resolveLimit(String path, String method) {
        if (path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/register") || path.startsWith("/api/v1/auth/otp")) {
            return 5;
        }
        if (path.startsWith("/api/v1/public/track")) {
            return 30;
        }
        if (path.equals("/api/v1/complaints") && "POST".equalsIgnoreCase(method)) {
            return 10;
        }
        return 0;
    }

    private String bucketGroup(String path) {
        if (path.startsWith("/api/v1/auth")) return "auth";
        if (path.startsWith("/api/v1/public/track")) return "track";
        return "submit";
    }
}
