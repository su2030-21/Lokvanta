package com.lokvanta.knowledge;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Daily, idempotent check of the enabled public sources. It never edits a live item: a changed page becomes one
 * knowledge_pending row (unique per source and content hash, so re-running changes nothing) for an admin to review.
 * Every run, good or bad, is written to knowledge_sync_log.
 */
@Service
public class KnowledgeSync {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeSync.class);
    private static final int MAX_CHARS = 20_000;

    private final JdbcClient jdbc;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NORMAL).build();

    public KnowledgeSync(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 30 2 * * *", zone = "Asia/Kolkata")
    @Transactional
    public void syncAll() {
        // One instance runs it at a time.
        if (!Boolean.TRUE.equals(jdbc.sql("SELECT pg_try_advisory_xact_lock(904202)").query(Boolean.class).single())) return;
        List<Map<String, Object>> sources = jdbc.sql("SELECT id, url FROM knowledge_sources WHERE enabled = TRUE ORDER BY id").query().listOfRows();
        for (var s : sources) {
            long id = ((Number) s.get("id")).longValue();
            String url = (String) s.get("url");
            try {
                String text = fetchAllowed(url);
                if (text == null) {
                    record(id, false, false, "Skipped: robots.txt disallows crawling or the page is not available");
                    continue;
                }
                String hash = sha256(text);
                String current = jdbc.sql("""
                    SELECT i.content FROM knowledge_items i JOIN knowledge_sources ks ON ks.group_key = i.group_key AND ks.language = i.language
                    WHERE ks.id = :s
                    """).param("s", id).query(String.class).optional().orElse("");
                int added = hash.equals(sha256(current)) ? 0 : jdbc.sql("""
                    INSERT INTO knowledge_pending (source_id, new_content, new_hash) VALUES (:s, :c, :h)
                    ON CONFLICT (source_id, new_hash) DO NOTHING
                    """).param("s", id).param("c", text).param("h", hash).update();
                record(id, true, added > 0, added > 0 ? "Change detected, waiting for review" : "No change");
            } catch (Exception e) {
                log.warn("knowledge sync failed for source {}: {}", id, e.toString());
                record(id, false, false, "Failed: " + e.getClass().getSimpleName());
            }
            jdbc.sql("UPDATE knowledge_sources SET last_checked_at = now() WHERE id = :id").param("id", id).update();
        }
    }

    private void record(long sourceId, boolean ok, boolean changed, String detail) {
        jdbc.sql("INSERT INTO knowledge_sync_log (source_id, ok, changed, detail) VALUES (:s, :ok, :c, :d)")
            .param("s", sourceId).param("ok", ok).param("c", changed).param("d", detail).update();
    }

    /** Returns the page text, or null when robots.txt forbids the whole site or the page is not a plain 200. */
    private String fetchAllowed(String url) throws Exception {
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme())) return null;
        var robots = http.send(request(URI.create("https://" + uri.getHost() + "/robots.txt")), HttpResponse.BodyHandlers.ofString());
        if (robots.statusCode() == 200 && disallowsAll(robots.body())) return null;
        var res = http.send(request(uri), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) return null;
        String text = htmlToText(res.body());
        return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
    }

    private static HttpRequest request(URI uri) {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).header("User-Agent", "LokvantaBot/1.0 (civic information sync)").GET().build();
    }

    /** shortcut: only a blanket "Disallow: /" under "User-agent: *" is honoured; add a real robots parser for per-path rules. */
    static boolean disallowsAll(String robots) {
        boolean star = false;
        for (String line : robots.split("\\R")) {
            String l = line.trim().toLowerCase();
            if (l.startsWith("user-agent:")) star = l.substring(11).trim().equals("*");
            else if (star && l.equals("disallow: /")) return true;
        }
        return false;
    }

    static String htmlToText(String html) {
        return html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ").replaceAll("(?s)<[^>]+>", " ")
            .replace("&nbsp;", " ").replace("&amp;", "&").replaceAll("\\s+", " ").trim();
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
}
