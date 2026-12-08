package com.lokvanta.knowledge;

import java.net.InetAddress;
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

/**
 * Daily, idempotent check of the enabled public sources. It never edits a live item: a changed page becomes one
 * knowledge_pending row (unique per source and content hash, so re-running changes nothing) for an admin to review.
 * Every run, good or bad, is written to knowledge_sync_log.
 */
@Service
public class KnowledgeSync {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeSync.class);
    private static final int MAX_CHARS = 20_000;
    private static final int MAX_BYTES = 500_000;

    private final JdbcClient jdbc;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    public KnowledgeSync(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 30 2 * * *", zone = "Asia/Kolkata")
    public void syncAll() {
        List<Map<String, Object>> sources = jdbc.sql("SELECT id, url FROM knowledge_sources WHERE enabled = TRUE ORDER BY id").query().listOfRows();
        for (var s : sources) {
            long id = ((Number) s.get("id")).longValue();
            // Claim the source with one atomic UPDATE (no long transaction around the network calls); a second instance
            // or a re-run within the hour skips it.
            int claimed = jdbc.sql("""
                UPDATE knowledge_sources SET last_checked_at = now()
                WHERE id = :id AND (last_checked_at IS NULL OR last_checked_at < now() - interval '1 hour')
                """).param("id", id).update();
            if (claimed == 0) continue;
            try {
                String text = fetchAllowed((String) s.get("url"));
                if (text == null) {
                    record(id, false, false, "Skipped: not allowed (robots.txt, private address) or the page is not available");
                    continue;
                }
                String hash = sha256(text);
                String last = jdbc.sql("SELECT last_hash FROM knowledge_sources WHERE id = :id").param("id", id).query(String.class).optional().orElse(null);
                int added = hash.equals(last) ? 0 : jdbc.sql("""
                    INSERT INTO knowledge_pending (source_id, new_content, new_hash) VALUES (:s, :c, :h)
                    ON CONFLICT (source_id, new_hash) DO NOTHING
                    """).param("s", id).param("c", text).param("h", hash).update();
                jdbc.sql("UPDATE knowledge_sources SET last_hash = :h WHERE id = :id").param("h", hash).param("id", id).update();
                record(id, true, added > 0, added > 0 ? "Change detected, waiting for review" : "No change");
            } catch (Exception e) {
                log.warn("knowledge sync failed for source {}: {}", id, e.toString());
                record(id, false, false, "Failed: " + e.getClass().getSimpleName());
            }
        }
    }

    private void record(long sourceId, boolean ok, boolean changed, String detail) {
        jdbc.sql("INSERT INTO knowledge_sync_log (source_id, ok, changed, detail) VALUES (:s, :ok, :c, :d)")
            .param("s", sourceId).param("ok", ok).param("c", changed).param("d", detail).update();
    }

    /** Returns the page text, or null when the host is not public, robots.txt forbids the path, or the page is not a plain 200. */
    private String fetchAllowed(String url) throws Exception {
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) || !isPublicHost(uri.getHost())) return null;
        var robots = http.send(request(URI.create("https://" + uri.getHost() + "/robots.txt")), HttpResponse.BodyHandlers.ofInputStream());
        try (var in = robots.body()) {
            String body = new String(in.readNBytes(MAX_BYTES), StandardCharsets.UTF_8);
            if (robots.statusCode() == 200 && disallows(body, uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath())) return null;
        }
        var res = http.send(request(uri), HttpResponse.BodyHandlers.ofInputStream());
        try (var in = res.body()) {
            if (res.statusCode() != 200) return null;
            // Read at most MAX_BYTES so a huge or endless response cannot exhaust memory.
            String text = htmlToText(new String(in.readNBytes(MAX_BYTES), StandardCharsets.UTF_8));
            return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
        }
    }

    /**
     * SSRF guard: every address the host resolves to must be public. shortcut: the name is resolved again when connecting,
     * so a DNS-rebinding attacker could still win the race; pin the resolved IP if sources ever come from untrusted people.
     */
    static boolean isPublicHost(String host) {
        if (host == null || host.isBlank()) return false;
        try {
            for (var a : InetAddress.getAllByName(host)) {
                if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
                byte[] b = a.getAddress();
                if (b.length == 4 && (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 0x40) return false; // 100.64.0.0/10 carrier-grade NAT
                if (b.length == 16 && (b[0] & 0xFE) == 0xFC) return false; // fc00::/7 unique local
            }
            return true;
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }

    private static HttpRequest request(URI uri) {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).header("User-Agent", "LokvantaBot/1.0 (civic information sync)").GET().build();
    }

    /** Honours Disallow rules under "User-agent: *" by path prefix (no wildcards or Allow overrides: add a full parser if a source needs them). */
    static boolean disallows(String robots, String path) {
        boolean star = false;
        for (String line : robots.split("\\R")) {
            String l = line.split("#", 2)[0].trim();
            String lower = l.toLowerCase();
            if (lower.startsWith("user-agent:")) star = lower.substring(11).trim().equals("*");
            else if (star && lower.startsWith("disallow:")) {
                String rule = l.substring(9).trim();
                if (!rule.isEmpty() && path.startsWith(rule)) return true;
            }
        }
        return false;
    }

    static String htmlToText(String html) {
        return html.replaceAll("(?is)<(script|style|nav|header|footer|aside)[^>]*>.*?</\\1>", " ").replaceAll("(?s)<[^>]+>", " ")
            .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&amp;", "&").replaceAll("\\s+", " ").trim();
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
}
