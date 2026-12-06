package com.lokvanta.complaints;

import com.lokvanta.common.AuditService;
import com.lokvanta.common.LokvantaPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class ComplaintService {
    private final JdbcClient jdbc;
    private final SlaCalculator sla;
    private final SseHub sseHub;
    private final AuditService audit;

    public ComplaintService(JdbcClient jdbc, SlaCalculator sla, SseHub sseHub, AuditService audit) {
        this.jdbc = jdbc;
        this.sla = sla;
        this.sseHub = sseHub;
        this.audit = audit;
    }

    public record SubmitReq(String categoryCode, String zone, String ward, String title, String description) {}

    @Transactional
    public Map<String, Object> submit(LokvantaPrincipal me, SubmitReq req, String idempotencyKey) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existingId = jdbc.sql("SELECT complaint_id FROM idempotency_keys WHERE idempotency_key = :k AND user_id = :u")
                .param("k", idempotencyKey)
                .param("u", me.id())
                .query(Long.class)
                .optional();
            if (existingId.isPresent()) {
                return findByIdForCitizen(existingId.get(), me.id());
            }
        }

        var cat = jdbc.sql("""
            SELECT c.id, c.department_id, c.default_priority, c.sla_hours, d.code AS dept_code
            FROM categories c JOIN departments d ON d.id = c.department_id
            WHERE lower(c.code) = lower(:code)
            """)
            .param("code", req.categoryCode())
            .query((rs, n) -> new CatRow(rs.getLong("id"), rs.getLong("department_id"), rs.getString("default_priority"), rs.getInt("sla_hours"), rs.getString("dept_code")))
            .optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown categoryCode"));

        Long seq = jdbc.sql("SELECT nextval('complaint_ref_seq')").query(Long.class).single();
        String refId = String.format("LKV-2026-%s-%06d", cat.deptCode(), seq);
        Instant slaDue = sla.addBusinessHours(Instant.now(), cat.slaHours());

        Long officerId = jdbc.sql("""
            SELECT u.id FROM users u
            WHERE u.role = 'OFFICER' AND u.department_id = :deptId AND u.active = TRUE
            ORDER BY (
                SELECT COUNT(*) FROM complaints c
                WHERE c.officer_id = u.id AND c.resolved_at IS NULL
            ) ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """)
            .param("deptId", cat.departmentId())
            .query(Long.class)
            .optional()
            .orElse(null);

        String initialStatus = officerId == null ? "SUBMITTED" : "ASSIGNED";
        Long complaintId = jdbc.sql("""
            INSERT INTO complaints (
                reference_id, citizen_id, officer_id, department_id, category_id,
                zone, ward, title, description, status, priority, sla_due_at
            ) VALUES (
                :refId, :citizenId, :officerId, :deptId, :catId,
                :zone, :ward, :title, :desc, :status, :priority, :slaDue
            ) RETURNING id
            """)
            .param("refId", refId)
            .param("citizenId", me.id())
            .param("officerId", officerId)
            .param("deptId", cat.departmentId())
            .param("catId", cat.id())
            .param("zone", req.zone())
            .param("ward", req.ward())
            .param("title", req.title())
            .param("desc", req.description())
            .param("status", initialStatus)
            .param("priority", cat.priority())
            .param("slaDue", Timestamp.from(slaDue))
            .query(Long.class)
            .single();

        addEvent(complaintId, me.id(), me.name(), "SUBMITTED", "Complaint filed by citizen.", true);
        if (officerId != null) {
            addEvent(complaintId, null, "System Router", "ASSIGNED", "Auto-assigned to department officer.", true);
        }

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            jdbc.sql("INSERT INTO idempotency_keys (idempotency_key, user_id, complaint_id) VALUES (:k, :u, :c)")
                .param("k", idempotencyKey)
                .param("u", me.id())
                .param("c", complaintId)
                .update();
        }

        audit.log(me.id(), "COMPLAINT_CREATED", "COMPLAINT", refId, "{}");
        sseHub.publish(refId, initialStatus);
        return findByIdForCitizen(complaintId, me.id());
    }

    public Map<String, Object> trackPublic(String referenceId) {
        var row = jdbc.sql("""
            SELECT c.id, c.reference_id, c.title, c.zone, c.ward, c.status, c.priority,
                   c.sla_due_at, c.escalation_level, d.name AS department
            FROM complaints c JOIN departments d ON d.id = c.department_id
            WHERE upper(c.reference_id) = upper(:ref)
            """)
            .param("ref", referenceId.trim())
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        var timeline = jdbc.sql("""
            SELECT id, actor_label AS actor, action, note, created_at
            FROM complaint_events WHERE complaint_id = :cid AND is_public = TRUE
            ORDER BY created_at ASC
            """)
            .param("cid", row.get("id"))
            .query()
            .listOfRows();

        row.put("timeline", timeline);
        row.remove("id");
        return row;
    }

    public List<Map<String, Object>> listMine(Long citizenId) {
        return jdbc.sql("""
            SELECT c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.rating, d.name AS department
            FROM complaints c JOIN departments d ON d.id = c.department_id
            WHERE c.citizen_id = :cid ORDER BY c.created_at DESC
            """)
            .param("cid", citizenId)
            .query()
            .listOfRows();
    }

    public List<Map<String, Object>> listStaffQueue(LokvantaPrincipal staff) {
        if ("OFFICER".equals(staff.role())) {
            return jdbc.sql("""
                SELECT c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.escalation_level
                FROM complaints c WHERE c.officer_id = :oid AND c.resolved_at IS NULL
                ORDER BY c.sla_due_at ASC
                """)
                .param("oid", staff.id())
                .query()
                .listOfRows();
        }
        return jdbc.sql("""
            SELECT c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.escalation_level
            FROM complaints c WHERE c.resolved_at IS NULL
            ORDER BY c.escalation_level DESC, c.sla_due_at ASC
            """)
            .query()
            .listOfRows();
    }

    @Transactional
    public Map<String, Object> staffUpdateStatus(LokvantaPrincipal staff, String refId, String nextStatus, String remarks) {
        if ("RESOLVED".equals(nextStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Officers cannot self-close; use RESOLUTION_PROPOSED");
        }
        var row = jdbc.sql("SELECT id, officer_id, status, paused_at FROM complaints WHERE upper(reference_id) = upper(:ref)")
            .param("ref", refId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        if ("OFFICER".equals(staff.role()) && !staff.id().equals(row.get("officer_id"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }

        Long cid = ((Number) row.get("id")).longValue();
        Instant now = Instant.now();
        if ("AWAITING_INFORMATION".equals(nextStatus)) {
            jdbc.sql("UPDATE complaints SET status = 'AWAITING_INFORMATION', paused_at = :now, updated_at = :now WHERE id = :id")
                .param("now", Timestamp.from(now))
                .param("id", cid)
                .update();
        } else if ("RESOLUTION_PROPOSED".equals(nextStatus)) {
            jdbc.sql("UPDATE complaints SET status = 'RESOLUTION_PROPOSED', proposed_at = :now, updated_at = :now WHERE id = :id")
                .param("now", Timestamp.from(now))
                .param("id", cid)
                .update();
            enqueueCitizenMail(cid, "Resolution proposed for " + refId, "Please review and accept/reopen in Lokvanta.");
        } else {
            jdbc.sql("UPDATE complaints SET status = :st, updated_at = :now WHERE id = :id")
                .param("st", nextStatus)
                .param("now", Timestamp.from(now))
                .param("id", cid)
                .update();
        }

        addEvent(cid, staff.id(), staff.name(), nextStatus, remarks == null ? nextStatus : remarks, true);
        sseHub.publish(refId, nextStatus);
        return Map.of("referenceId", refId, "status", nextStatus);
    }

    @Transactional
    public Map<String, Object> citizenAccept(Long citizenId, String refId, int rating) {
        if (rating < 1 || rating > 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rating must be 1..5");
        }
        var row = jdbc.sql("SELECT id, citizen_id, status FROM complaints WHERE upper(reference_id) = upper(:ref)")
            .param("ref", refId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        if (!citizenId.equals(((Number) row.get("citizen_id")).longValue())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }

        Long cid = ((Number) row.get("id")).longValue();
        jdbc.sql("UPDATE complaints SET status = 'RESOLVED', rating = :r, resolved_at = now(), updated_at = now() WHERE id = :id")
            .param("r", rating)
            .param("id", cid)
            .update();

        addEvent(cid, citizenId, "Citizen", "RESOLVED", "Citizen accepted fix with rating " + rating + "/5.", true);
        enqueueCitizenMail(cid, "Complaint " + refId + " resolved", "Thank you for verifying the resolution.");
        sseHub.publish(refId, "RESOLVED");
        return Map.of("referenceId", refId, "status", "RESOLVED", "rating", rating);
    }

    @Transactional
    public Map<String, Object> citizenReopen(Long citizenId, String refId, String reason) {
        var row = jdbc.sql("SELECT id, citizen_id, paused_at, paused_business_ms, sla_due_at FROM complaints WHERE upper(reference_id) = upper(:ref)")
            .param("ref", refId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        if (!citizenId.equals(((Number) row.get("citizen_id")).longValue())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }

        Long cid = ((Number) row.get("id")).longValue();
        Timestamp pausedTs = (Timestamp) row.get("paused_at");
        long extraMs = pausedTs == null ? 0L : sla.pausedMillis(pausedTs.toInstant(), Instant.now());
        Timestamp dueTs = (Timestamp) row.get("sla_due_at");
        Instant newDue = dueTs.toInstant().plusMillis(extraMs);

        jdbc.sql("""
            UPDATE complaints
            SET status = 'REOPENED', paused_at = NULL, paused_business_ms = paused_business_ms + :extra,
                sla_due_at = :newDue, resolved_at = NULL, updated_at = now()
            WHERE id = :id
            """)
            .param("extra", extraMs)
            .param("newDue", Timestamp.from(newDue))
            .param("id", cid)
            .update();

        addEvent(cid, citizenId, "Citizen", "REOPENED", reason == null ? "Reopened by citizen." : reason, true);
        sseHub.publish(refId, "REOPENED");
        return Map.of("referenceId", refId, "status", "REOPENED");
    }

    private Map<String, Object> findByIdForCitizen(Long complaintId, Long citizenId) {
        return jdbc.sql("""
            SELECT c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, d.name AS department
            FROM complaints c JOIN departments d ON d.id = c.department_id
            WHERE c.id = :id AND c.citizen_id = :cid
            """)
            .param("id", complaintId)
            .param("cid", citizenId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));
    }

    private void addEvent(Long cid, Long actorId, String actorLabel, String action, String note, boolean isPublic) {
        jdbc.sql("""
            INSERT INTO complaint_events (complaint_id, actor_id, actor_label, action, note, is_public)
            VALUES (:cid, :aid, :alabel, :act, :note, :pub)
            """)
            .param("cid", cid)
            .param("aid", actorId)
            .param("alabel", actorLabel)
            .param("act", action)
            .param("note", note)
            .param("pub", isPublic)
            .update();
    }

    private void enqueueCitizenMail(Long complaintId, String subject, String body) {
        jdbc.sql("""
            INSERT INTO notification_outbox (recipient_email, subject, body)
            SELECT u.email, :subj, :body FROM complaints c JOIN users u ON u.id = c.citizen_id WHERE c.id = :cid
            """)
            .param("subj", subject)
            .param("body", body)
            .param("cid", complaintId)
            .update();
    }

    private record CatRow(Long id, Long departmentId, String priority, int slaHours, String deptCode) {}
}
