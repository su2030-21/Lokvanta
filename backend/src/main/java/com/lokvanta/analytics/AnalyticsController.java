package com.lokvanta.analytics;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/public/analytics")
public class AnalyticsController {
    private static final long CACHE_MS = 30_000;

    private final JdbcClient jdbc;
    // shortcut: per-instance 30s cache stops this public endpoint from hammering the DB; use a shared cache when scaling out.
    private volatile Map<String, Object> cached;
    private volatile long cachedAt;

    public AnalyticsController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        var hit = cached;
        if (hit != null && System.currentTimeMillis() - cachedAt < CACHE_MS) return hit;

        var t = jdbc.sql("""
            SELECT COUNT(*) AS total,
                   COUNT(*) FILTER (WHERE resolved_at IS NOT NULL) AS resolved,
                   COUNT(*) FILTER (WHERE resolved_at IS NOT NULL AND resolved_at <= sla_due_at) AS within_sla,
                   COUNT(*) FILTER (WHERE escalation_level >= 1) AS escalated,
                   COALESCE(ROUND(AVG(rating), 2), 0) AS avg_rating
            FROM complaints
            """).query().singleRow();

        var byDept = jdbc.sql("""
            SELECT d.name AS department, COUNT(c.id) AS total,
                   COUNT(c.id) FILTER (WHERE c.resolved_at IS NOT NULL) AS closed
            FROM departments d LEFT JOIN complaints c ON c.department_id = d.id
            GROUP BY d.name ORDER BY total DESC
            """).query().listOfRows();

        var result = Map.<String, Object>of(
            "totalComplaints", t.get("total"),
            "resolvedComplaints", t.get("resolved"),
            "withinSlaCount", t.get("within_sla"),
            "escalatedCount", t.get("escalated"),
            "avgSatisfaction", ((Number) t.get("avg_rating")).doubleValue(),
            "byDepartment", byDept.stream().map(Map::copyOf).toList()
        );
        cached = result;
        cachedAt = System.currentTimeMillis();
        return result;
    }

    @GetMapping(value = "/export.csv", produces = "text/csv")
    public ResponseEntity<String> exportCsv() {
        var rows = jdbc.sql("""
            SELECT d.name AS department, COUNT(c.id) AS total,
                   COUNT(c.id) FILTER (WHERE c.resolved_at IS NOT NULL) AS closed
            FROM departments d LEFT JOIN complaints c ON c.department_id = d.id
            GROUP BY d.name ORDER BY d.name
            """).query().listOfRows();

        StringBuilder sb = new StringBuilder("Department,Total,Closed\n");
        for (var r : rows) {
            sb.append('"').append(String.valueOf(r.get("department")).replace("\"", "\"\"")).append('"')
              .append(',').append(r.get("total"))
              .append(',').append(r.get("closed")).append('\n');
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=lokvanta-department-report.csv")
            .body(sb.toString());
    }
}
