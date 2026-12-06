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
    private final JdbcClient jdbc;

    public AnalyticsController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        var total = jdbc.sql("SELECT COUNT(*) FROM complaints").query(Long.class).single();
        var resolved = jdbc.sql("SELECT COUNT(*) FROM complaints WHERE resolved_at IS NOT NULL").query(Long.class).single();
        var withinSla = jdbc.sql("SELECT COUNT(*) FROM complaints WHERE resolved_at IS NOT NULL AND resolved_at <= sla_due_at").query(Long.class).single();
        var escalated = jdbc.sql("SELECT COUNT(*) FROM complaints WHERE escalation_level >= 1").query(Long.class).single();
        var avgRating = jdbc.sql("SELECT COALESCE(ROUND(AVG(rating), 2), 0) FROM complaints WHERE rating IS NOT NULL").query(Double.class).single();

        var byDept = jdbc.sql("""
            SELECT d.name AS department, COUNT(c.id) AS total,
                   COUNT(c.id) FILTER (WHERE c.resolved_at IS NOT NULL) AS closed
            FROM departments d LEFT JOIN complaints c ON c.department_id = d.id
            GROUP BY d.name ORDER BY total DESC
            """).query().listOfRows();

        return Map.of(
            "totalComplaints", total == null ? 0 : total,
            "resolvedComplaints", resolved == null ? 0 : resolved,
            "withinSlaCount", withinSla == null ? 0 : withinSla,
            "escalatedCount", escalated == null ? 0 : escalated,
            "avgSatisfaction", avgRating == null ? 0.0 : avgRating,
            "byDepartment", byDept
        );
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
