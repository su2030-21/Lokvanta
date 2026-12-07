package com.lokvanta.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sends queued mail through Resend's HTTP API. Does nothing until MAIL_API_KEY is set, so rows simply wait. */
@Service
public class MailWorker {
    private static final Logger log = LoggerFactory.getLogger(MailWorker.class);
    static final int MAX_ATTEMPTS = 5;

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final String apiKey;
    private final String from;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public MailWorker(JdbcClient jdbc, ObjectMapper json,
                      @Value("${lokvanta.mail-api-key:}") String apiKey,
                      @Value("${lokvanta.mail-from:Lokvanta <no-reply@example.com>}") String from) {
        this.jdbc = jdbc;
        this.json = json;
        this.apiKey = apiKey;
        this.from = from;
    }

    /** Claims a small batch with SKIP LOCKED so two instances never send the same row. */
    @Scheduled(fixedDelay = 15_000)
    @Transactional
    public void drain() {
        if (apiKey.isBlank()) return;
        List<Map<String, Object>> batch = jdbc.sql("""
            SELECT id, recipient_email, subject, body, attempts FROM notification_outbox
            WHERE status = 'PENDING' AND next_attempt_at <= now()
            ORDER BY id LIMIT 20 FOR UPDATE SKIP LOCKED
            """).query().listOfRows();
        for (var row : batch) {
            long id = ((Number) row.get("id")).longValue();
            int attempts = ((Number) row.get("attempts")).intValue() + 1;
            try {
                send((String) row.get("recipient_email"), (String) row.get("subject"), (String) row.get("body"));
                jdbc.sql("UPDATE notification_outbox SET status = 'SENT', sent_at = now(), attempts = :a, last_error = NULL WHERE id = :id")
                    .param("a", attempts).param("id", id).update();
            } catch (Exception e) {
                log.warn("mail {} failed (attempt {}): {}", id, attempts, e.toString());
                // Backoff 1, 2, 4, 8 minutes, then give up and keep the error for an operator.
                jdbc.sql("""
                    UPDATE notification_outbox SET attempts = :a, last_error = :err,
                        status = CASE WHEN CAST(:a AS int) >= :max THEN 'FAILED' ELSE 'PENDING' END,
                        next_attempt_at = now() + make_interval(mins => power(2, CAST(:a AS int) - 1)::int)
                    WHERE id = :id
                    """)
                    .param("a", attempts).param("max", MAX_ATTEMPTS)
                    .param("err", String.valueOf(e.getMessage()).substring(0, Math.min(500, String.valueOf(e.getMessage()).length())))
                    .param("id", id).update();
            }
        }
    }

    private void send(String to, String subject, String body) throws Exception {
        String payload = json.writeValueAsString(Map.of("from", from, "to", List.of(to), "subject", subject, "text", body));
        var req = HttpRequest.newBuilder(URI.create("https://api.resend.com/emails"))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer " + apiKey)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload))
            .build();
        var res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            throw new IllegalStateException("mail provider returned " + res.statusCode());
        }
    }
}
