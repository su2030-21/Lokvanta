package com.lokvanta.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lokvanta.common.AuditService;
import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Public BBMP/Lokvanta information: search, idempotent seeding, and the review workflow for changed sources. */
@Service
public class KnowledgeService implements ApplicationRunner {
    public record Item(long id, String groupKey, String language, String title, String content, String topic,
                       String sourceUrl, String reviewStatus, String translationKind, String lastVerifiedAt, double score) {}

    private static final double MIN_SCORE = 0.34;

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final AuditService audit;

    public KnowledgeService(JdbcClient jdbc, ObjectMapper json, AuditService audit) {
        this.jdbc = jdbc;
        this.json = json;
        this.audit = audit;
    }

    /**
     * Best matches for a question, preferring the requested language. Only APPROVED and UNREVIEWED items are searched;
     * PLACEHOLDER and REJECTED items never reach a citizen. shortcut: scored in Java over all items (fine for hundreds of
     * items, and safe for Kannada); move to Postgres full-text or pgvector if the collection grows past a few thousand.
     */
    public List<Item> search(String query, String language, int limit) {
        List<String> keywords = ChatText.keywords(query);
        if (keywords.isEmpty()) return List.of();
        return jdbc.sql("""
            SELECT id, group_key, language, title, content, topic, source_url, review_status, translation_kind,
                   to_char(last_verified_at, 'YYYY-MM-DD') AS verified
            FROM knowledge_items WHERE review_status IN ('APPROVED', 'UNREVIEWED')
            """)
            .query((rs, n) -> {
                String text = rs.getString("title") + " " + rs.getString("title") + " " + rs.getString("content");
                double score = ChatText.score(keywords, text);
                return new Item(rs.getLong("id"), rs.getString("group_key"), rs.getString("language").trim(), rs.getString("title"),
                    rs.getString("content"), rs.getString("topic"), rs.getString("source_url"), rs.getString("review_status"),
                    rs.getString("translation_kind"), rs.getString("verified"), score);
            })
            .list().stream()
            .filter(i -> i.score() >= MIN_SCORE)
            .sorted(Comparator.comparingDouble((Item i) -> i.score() + (i.language().equals(language) ? 0.5 : 0)).reversed())
            .limit(Math.max(1, Math.min(limit, 10)))
            .toList();
    }

    /** Inserts the bundled items once. Existing rows are never overwritten, so reviewed edits survive a restart. */
    @Override
    public void run(ApplicationArguments args) throws IOException {
        try (InputStream seed = new ClassPathResource("knowledge/seed.json").getInputStream();
             InputStream ph = new ClassPathResource("knowledge/placeholders.json").getInputStream()) {
            for (JsonNode g : json.readTree(seed)) {
                insert(g.get("group").asText(), "en", g.get("topic").asText(), g.get("en"), "APPROVED", "ORIGINAL");
                insert(g.get("group").asText(), "kn", g.get("topic").asText(), g.get("kn"), "UNREVIEWED", "MACHINE");
            }
            for (JsonNode p : json.readTree(ph)) {
                jdbc.sql("""
                    INSERT INTO knowledge_items (group_key, language, title, content, topic, review_status, translation_kind)
                    VALUES (:g, 'en', :t, 'PLACEHOLDER: maintainers must supply this from a verified official source.', :topic, 'PLACEHOLDER', 'ORIGINAL')
                    ON CONFLICT (group_key, language) DO NOTHING
                    """)
                    .param("g", p.get("group").asText()).param("t", p.get("title").asText()).param("topic", p.get("topic").asText()).update();
            }
        }
    }

    private void insert(String group, String lang, String topic, JsonNode n, String status, String kind) {
        jdbc.sql("""
            INSERT INTO knowledge_items (group_key, language, title, content, topic, review_status, translation_kind, last_verified_at)
            VALUES (:g, :l, :t, :c, :topic, :s, :k, now())
            ON CONFLICT (group_key, language) DO NOTHING
            """)
            .param("g", group).param("l", lang).param("t", n.get("title").asText()).param("c", n.get("content").asText())
            .param("topic", topic).param("s", status).param("k", kind).update();
    }

    // ---- admin workflow --------------------------------------------------------------------------------------------

    public Map<String, Object> addSource(long adminId, String url, String groupKey, String language, boolean enabled) {
        Long itemId = jdbc.sql("SELECT id FROM knowledge_items WHERE group_key = :g AND language = :l")
            .param("g", groupKey).param("l", language).query(Long.class).optional().orElse(null);
        if (itemId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No knowledge item for that group and language");
        Long id = jdbc.sql("""
            INSERT INTO knowledge_sources (url, group_key, language, enabled) VALUES (:u, :g, :l, :e)
            ON CONFLICT (url) DO UPDATE SET enabled = :e RETURNING id
            """)
            .param("u", url).param("g", groupKey).param("l", language).param("e", enabled).query(Long.class).single();
        audit.log(adminId, "KNOWLEDGE_SOURCE_SET", "KNOWLEDGE_SOURCE", String.valueOf(id), Map.of("enabled", enabled));
        return Map.of("id", id, "enabled", enabled);
    }

    public List<Map<String, Object>> pending() {
        return jdbc.sql("""
            SELECT p.id, s.url, s.group_key, s.language, p.detected_at, left(p.new_content, 400) AS preview
            FROM knowledge_pending p JOIN knowledge_sources s ON s.id = p.source_id
            WHERE p.status = 'PENDING' ORDER BY p.id
            """).query().listOfRows();
    }

    /** Publishes a detected change: the old text is kept in knowledge_item_versions first, so it can be rolled back. */
    @Transactional
    public Map<String, Object> approve(long adminId, long pendingId, String reviewStatus) {
        if (!List.of("APPROVED", "UNREVIEWED").contains(reviewStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reviewStatus must be APPROVED or UNREVIEWED");
        }
        var row = jdbc.sql("""
            SELECT p.new_content, i.id AS item_id FROM knowledge_pending p
            JOIN knowledge_sources s ON s.id = p.source_id
            JOIN knowledge_items i ON i.group_key = s.group_key AND i.language = s.language
            WHERE p.id = :id AND p.status = 'PENDING' FOR UPDATE OF p, i
            """).param("id", pendingId).query().listOfRows().stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No pending change with that id"));
        long itemId = ((Number) row.get("item_id")).longValue();
        snapshot(itemId, adminId);
        jdbc.sql("""
            UPDATE knowledge_items SET content = :c, review_status = :s, version = version + 1, retrieved_at = now(),
                   last_verified_at = now(), updated_at = now() WHERE id = :id
            """).param("c", row.get("new_content")).param("s", reviewStatus).param("id", itemId).update();
        jdbc.sql("UPDATE knowledge_pending SET status = 'APPROVED', decided_by = :a, decided_at = now() WHERE id = :id")
            .param("a", adminId).param("id", pendingId).update();
        audit.log(adminId, "KNOWLEDGE_PUBLISHED", "KNOWLEDGE_ITEM", String.valueOf(itemId), Map.of("pendingId", pendingId));
        return Map.of("itemId", itemId, "status", "PUBLISHED");
    }

    public Map<String, Object> reject(long adminId, long pendingId) {
        int n = jdbc.sql("UPDATE knowledge_pending SET status = 'REJECTED', decided_by = :a, decided_at = now() WHERE id = :id AND status = 'PENDING'")
            .param("a", adminId).param("id", pendingId).update();
        if (n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No pending change with that id");
        audit.log(adminId, "KNOWLEDGE_REJECTED", "KNOWLEDGE_PENDING", String.valueOf(pendingId), Map.of());
        return Map.of("status", "REJECTED");
    }

    /** Restores the newest saved version of an item (the current text is saved first, so rollback can itself be undone). */
    @Transactional
    public Map<String, Object> rollback(long adminId, long itemId) {
        jdbc.sql("SELECT id FROM knowledge_items WHERE id = :i FOR UPDATE").param("i", itemId).query(Long.class).optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such knowledge item"));
        var prev = jdbc.sql("SELECT id, title, content, review_status FROM knowledge_item_versions WHERE item_id = :i ORDER BY version DESC LIMIT 1")
            .param("i", itemId).query().listOfRows().stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No earlier version to restore"));
        snapshot(itemId, adminId);
        jdbc.sql("UPDATE knowledge_items SET title = :t, content = :c, review_status = :s, version = version + 1, updated_at = now() WHERE id = :id")
            .param("t", prev.get("title")).param("c", prev.get("content")).param("s", prev.get("review_status")).param("id", itemId).update();
        jdbc.sql("DELETE FROM knowledge_item_versions WHERE id = :id").param("id", prev.get("id")).update();
        audit.log(adminId, "KNOWLEDGE_ROLLED_BACK", "KNOWLEDGE_ITEM", String.valueOf(itemId), Map.of());
        return Map.of("itemId", itemId, "status", "ROLLED_BACK");
    }

    private void snapshot(long itemId, long adminId) {
        jdbc.sql("""
            INSERT INTO knowledge_item_versions (item_id, version, title, content, review_status, replaced_by)
            SELECT id, version, title, content, review_status, :a FROM knowledge_items WHERE id = :id
            """).param("a", adminId).param("id", itemId).update();
    }
}
