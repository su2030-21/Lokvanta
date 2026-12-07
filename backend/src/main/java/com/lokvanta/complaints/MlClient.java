package com.lokvanta.complaints;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Calls the internal ML service. Never fails the request: ML is assistive, the citizen can always pick manually. */
@Component
public class MlClient {
    private static final Logger log = LoggerFactory.getLogger(MlClient.class);

    private final AtomicLong failures = new AtomicLong();

    private final RestClient http;
    private final String key;
    private final double minConfidence;
    private final double minMargin;
    private final JdbcClient jdbc;

    public MlClient(
        @Value("${lokvanta.ml-service-url}") String url,
        @Value("${lokvanta.internal-ml-key}") String key,
        @Value("${lokvanta.ml-min-confidence}") double minConfidence,
        @Value("${lokvanta.ml-min-margin}") double minMargin,
        JdbcClient jdbc
    ) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2000);
        this.http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.key = key;
        this.minConfidence = minConfidence;
        this.minMargin = minMargin;
        if (key == null || key.isBlank()) log.warn("INTERNAL_ML_KEY is empty: ML suggestions will be rejected (401) by the ML service");
        this.jdbc = jdbc;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> suggest(String text) {
        var out = new LinkedHashMap<String, Object>();
        out.put("department", "");
        out.put("confidence", 0.0);
        out.put("categoryCode", null);
        try {
            Map<String, Object> res = http.post()
                .uri("/internal/ml/predict-complaint")
                .header("X-Internal-ML-Key", key)
                .body(Map.of("text", text))
                .retrieve()
                .body(Map.class);
            if (res == null) return out;
            String dept = String.valueOf(res.get("department"));
            double conf = ((Number) res.get("confidence")).doubleValue();
            out.put("department", dept);
            out.put("confidence", conf);
            // Missing margin (older ML service) counts as "unknown", so the suggestion is withheld.
            double margin = res.get("margin") instanceof Number m ? m.doubleValue() : 0.0;
            boolean offered = conf >= minConfidence && margin >= minMargin;
            log.info("ml suggestion dept={} confidence={} margin={} modelVersion={} offered={}", dept, conf, margin, res.get("modelVersion"), offered);
            if (offered) {
                out.put("categoryCode", jdbc.sql("SELECT code FROM categories WHERE name = :n")
                    .param("n", dept).query(String.class).optional().orElse(null));
            }
        } catch (Exception ex) {
            // ML down, slow or misconfigured (e.g. 401 from a key mismatch): return the empty suggestion, but make it visible.
            log.warn("ML suggest failed ({}), total failures={}: {}", ex.getClass().getSimpleName(), failures.incrementAndGet(), ex.getMessage());
        }
        return out;
    }
}
