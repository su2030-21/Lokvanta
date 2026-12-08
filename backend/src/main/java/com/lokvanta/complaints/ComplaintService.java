package com.lokvanta.complaints;

import com.lokvanta.common.AuditService;
import com.lokvanta.common.LokvantaPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Year;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class ComplaintService {
    private static final int DEFAULT_PAGE = 100;
    private static final int MAX_PAGE = 200;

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

    private record IdempotencyRow(Long complaintId, String requestHash) {}

    @Transactional
    public Map<String, Object> submit(LokvantaPrincipal me, SubmitReq req, String idempotencyKey) {
        boolean keyed = idempotencyKey != null && !idempotencyKey.isBlank();
        String requestHash = requestHash(req);
        if (keyed) {
            // Same user + same key are serialised until commit, so a double-click can never create two complaints.
            jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))")
                .param("k", me.id() + ":" + idempotencyKey)
                .query((rs, n) -> 1)
                .list();
            var existing = jdbc.sql("SELECT complaint_id, request_hash FROM idempotency_keys WHERE idempotency_key = :k AND user_id = :u")
                .param("k", idempotencyKey)
                .param("u", me.id())
                .query((rs, n) -> new IdempotencyRow(rs.getLong("complaint_id"), rs.getString("request_hash")))
                .optional();
            if (existing.isPresent()) {
                if (existing.get().requestHash() != null && !existing.get().requestHash().equals(requestHash)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "This Idempotency-Key was already used for a different complaint");
                }
                return findByIdForCitizen(existing.get().complaintId(), me.id());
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
        // Random suffix makes IDs unguessable: the public track endpoint can't be walked sequentially.
        String refId = String.format("LKV-%d-%s-%06d-%s", Year.now().getValue(), cat.deptCode(), seq, randomSuffix());
        Instant slaDue = sla.addBusinessHours(Instant.now(), cat.slaHours());

        Long officerId = pickOfficer(cat.departmentId());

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

        if (keyed) {
            jdbc.sql("INSERT INTO idempotency_keys (idempotency_key, user_id, complaint_id, request_hash) VALUES (:k, :u, :c, :h)")
                .param("k", idempotencyKey)
                .param("u", me.id())
                .param("c", complaintId)
                .param("h", requestHash)
                .update();
        }

        audit.log(me.id(), "COMPLAINT_CREATED", "COMPLAINT", refId, Map.of());
        sseHub.publish(refId, initialStatus);
        return findByIdForCitizen(complaintId, me.id());
    }

    /** Least-loaded active officer of a department, or null. Locks the row so concurrent callers pick different officers. */
    public Long pickOfficer(long departmentId) {
        return jdbc.sql("""
            SELECT u.id FROM users u
            WHERE u.role = 'OFFICER' AND u.department_id = :deptId AND u.active = TRUE
            ORDER BY (
                SELECT COUNT(*) FROM complaints c
                WHERE c.officer_id = u.id AND c.resolved_at IS NULL
            ) ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """)
            .param("deptId", departmentId)
            .query(Long.class)
            .optional()
            .orElse(null);
    }

    public Map<String, Object> trackPublic(String referenceId) {
        var row = jdbc.sql("""
            SELECT c.id, c.reference_id, c.title, c.zone, c.ward, c.status, c.priority,
                   c.sla_due_at, c.escalation_level, d.name AS department
            FROM complaints c JOIN departments d ON d.id = c.department_id
            WHERE c.reference_id = upper(:ref)
            """)
            .param("ref", referenceId.trim())
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        var timeline = jdbc.sql("""
            SELECT e.id,
                   CASE WHEN e.actor_id IS NULL THEN e.actor_label
                        WHEN e.actor_id = c.citizen_id THEN 'Citizen'
                        ELSE 'Department officer' END AS actor,
                   e.action, e.note, e.created_at
            FROM complaint_events e JOIN complaints c ON c.id = e.complaint_id
            WHERE e.complaint_id = :cid AND e.is_public = TRUE
            ORDER BY e.created_at ASC
            """)
            .param("cid", row.get("id"))
            .query()
            .listOfRows();

        row.put("timeline", timeline);
        row.remove("id");
        return row;
    }

    /** Newest first. Page with `before` = the `id` of the last row of the previous page. */
    public List<Map<String, Object>> listMine(Long citizenId, Long before, int limit) {
        return jdbc.sql("""
            SELECT c.id, c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.rating, d.name AS department
            FROM complaints c JOIN departments d ON d.id = c.department_id
            WHERE c.citizen_id = :cid AND (CAST(:before AS BIGINT) IS NULL OR c.id < CAST(:before AS BIGINT))
            ORDER BY c.id DESC LIMIT :limit
            """)
            .param("cid", citizenId)
            .param("before", before)
            .param("limit", clamp(limit))
            .query()
            .listOfRows();
    }

    /** shortcut: capped (not cursor-paged) because the queue is ordered by escalation/SLA; add a keyset cursor if a queue exceeds the cap. */
    public List<Map<String, Object>> listStaffQueue(LokvantaPrincipal staff, int limit) {
        if ("OFFICER".equals(staff.role())) {
            return jdbc.sql("""
                SELECT c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.escalation_level
                FROM complaints c WHERE c.officer_id = :oid AND c.resolved_at IS NULL
                ORDER BY c.sla_due_at ASC LIMIT :limit
                """)
                .param("oid", staff.id())
                .param("limit", clamp(limit))
                .query()
                .listOfRows();
        }
        return jdbc.sql("""
            SELECT c.reference_id, c.title, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.escalation_level
            FROM complaints c WHERE c.resolved_at IS NULL
              AND (CAST(:dept AS BIGINT) IS NULL OR c.department_id = CAST(:dept AS BIGINT))
            ORDER BY c.escalation_level DESC, c.sla_due_at ASC LIMIT :limit
            """)
            .param("dept", "SUPERVISOR".equals(staff.role()) ? staff.departmentId() : null)
            .param("limit", clamp(limit))
            .query()
            .listOfRows();
    }

    private static int clamp(int limit) {
        return limit <= 0 ? DEFAULT_PAGE : Math.min(limit, MAX_PAGE);
    }

    /**
     * Staff may only walk the allowed transitions (409 otherwise). `remarks` is an internal note and never shown publicly;
     * `publicNote` is what the citizen sees on the public timeline (a neutral default is used when it is empty).
     */
    @Transactional
    public Map<String, Object> staffUpdateStatus(LokvantaPrincipal staff, String refId, String nextStatus, String remarks, String publicNote) {
        if (!STAFF_STATUSES.contains(nextStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Status must be one of " + STAFF_STATUSES + " (only the citizen can close)");
        }
        var row = jdbc.sql("SELECT id, officer_id, department_id, status, paused_at, sla_due_at FROM complaints WHERE reference_id = upper(:ref) FOR UPDATE")
            .param("ref", refId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        if ("OFFICER".equals(staff.role()) && !staff.id().equals(row.get("officer_id"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }
        if ("SUPERVISOR".equals(staff.role()) && staff.departmentId() != null && !staff.departmentId().equals(row.get("department_id"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }
        String from = (String) row.get("status");
        if ("RESOLVED".equals(from)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Complaint is already resolved");
        }
        if (!STAFF_TRANSITIONS.getOrDefault(from, Set.of()).contains(nextStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot move a complaint from " + from + " to " + nextStatus);
        }

        Long cid = ((Number) row.get("id")).longValue();
        Instant now = Instant.now();
        int changed;
        if ("AWAITING_INFORMATION".equals(nextStatus)) {
            changed = jdbc.sql("UPDATE complaints SET status = 'AWAITING_INFORMATION', paused_at = COALESCE(paused_at, :now) WHERE id = :id AND status = :from")
                .param("now", Timestamp.from(now)).param("id", cid).param("from", from).update();
        } else if ("RESOLUTION_PROPOSED".equals(nextStatus)) {
            changed = jdbc.sql("UPDATE complaints SET status = 'RESOLUTION_PROPOSED', proposed_at = :now WHERE id = :id AND status = :from")
                .param("now", Timestamp.from(now)).param("id", cid).param("from", from).update();
            enqueueCitizenMail(cid, "PROPOSED", "Resolution proposed for " + refId, "Please review and accept/reopen in Lokvanta.");
        } else if ("AWAITING_INFORMATION".equals(from) && row.get("paused_at") != null) {
            // Resuming: the SLA clock was stopped, so push the due date out by the BUSINESS time spent waiting.
            Instant pausedAt = ((Timestamp) row.get("paused_at")).toInstant();
            Instant newDue = sla.extendDue(((Timestamp) row.get("sla_due_at")).toInstant(), pausedAt, now);
            changed = jdbc.sql("""
                UPDATE complaints SET status = 'IN_PROGRESS', paused_at = NULL,
                    paused_business_ms = paused_business_ms + :ms, sla_due_at = :due
                WHERE id = :id AND status = :from
                """)
                .param("ms", sla.businessMinutesBetween(pausedAt, now) * 60_000L)
                .param("due", Timestamp.from(newDue))
                .param("id", cid).param("from", from).update();
        } else {
            changed = jdbc.sql("UPDATE complaints SET status = 'IN_PROGRESS' WHERE id = :id AND status = :from")
                .param("id", cid).param("from", from).update();
        }
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Complaint was changed by someone else; reload and try again");
        }

        addEvent(cid, staff.id(), staff.name(), nextStatus, publicNote == null || publicNote.isBlank() ? defaultPublicNote(nextStatus) : publicNote.trim(), true);
        if (remarks != null && !remarks.isBlank()) {
            addEvent(cid, staff.id(), staff.name(), "NOTE", remarks.trim(), false);
        }
        audit.log(staff.id(), "STATUS_CHANGED", "COMPLAINT", refId, Map.of("from", from, "to", nextStatus));
        sseHub.publish(refId, nextStatus);
        return Map.of("referenceId", refId, "status", nextStatus);
    }

    @Transactional
    public Map<String, Object> citizenAccept(Long citizenId, String refId, int rating) {
        if (rating < 1 || rating > 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rating must be 1..5");
        }
        var row = jdbc.sql("SELECT id, citizen_id, status FROM complaints WHERE reference_id = upper(:ref)")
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
        int changed = jdbc.sql("UPDATE complaints SET status = 'RESOLVED', rating = :r, resolved_at = now() WHERE id = :id AND status = 'RESOLUTION_PROPOSED'")
            .param("r", rating)
            .param("id", cid)
            .update();
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Complaint is not awaiting your confirmation");
        }

        addEvent(cid, citizenId, "Citizen", "RESOLVED", "Citizen accepted fix with rating " + rating + "/5.", true);
        enqueueCitizenMail(cid, "RESOLVED", "Complaint " + refId + " resolved", "Thank you for verifying the resolution.");
        audit.log(citizenId, "RESOLUTION_ACCEPTED", "COMPLAINT", refId, Map.of("rating", rating));
        sseHub.publish(refId, "RESOLVED");
        return Map.of("referenceId", refId, "status", "RESOLVED", "rating", rating);
    }

    /** The reason is kept as a private note: citizens paste phone numbers and addresses into free text. */
    @Transactional
    public Map<String, Object> citizenReopen(Long citizenId, String refId, String reason) {
        var row = jdbc.sql("SELECT id, citizen_id, status, paused_at, sla_due_at FROM complaints WHERE reference_id = upper(:ref) FOR UPDATE")
            .param("ref", refId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));

        if (!citizenId.equals(((Number) row.get("citizen_id")).longValue())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }

        if (!"RESOLUTION_PROPOSED".equals(row.get("status")) && !"RESOLVED".equals(row.get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a proposed or resolved complaint can be reopened");
        }

        Long cid = ((Number) row.get("id")).longValue();
        Instant now = Instant.now();
        Timestamp pausedTs = (Timestamp) row.get("paused_at");
        Instant due = ((Timestamp) row.get("sla_due_at")).toInstant();
        Instant newDue = pausedTs == null ? due : sla.extendDue(due, pausedTs.toInstant(), now);
        long extraMs = pausedTs == null ? 0L : sla.businessMinutesBetween(pausedTs.toInstant(), now) * 60_000L;

        int changed = jdbc.sql("""
            UPDATE complaints
            SET status = 'REOPENED', paused_at = NULL, paused_business_ms = paused_business_ms + :extra,
                sla_due_at = :newDue, resolved_at = NULL, rating = NULL, proposed_at = NULL
            WHERE id = :id AND status IN ('RESOLUTION_PROPOSED', 'RESOLVED')
            """)
            .param("extra", extraMs)
            .param("newDue", Timestamp.from(newDue))
            .param("id", cid)
            .update();
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Complaint was changed by someone else; reload and try again");
        }

        addEvent(cid, citizenId, "Citizen", "REOPENED", "Reopened by citizen.", true);
        if (reason != null && !reason.isBlank()) {
            addEvent(cid, citizenId, "Citizen", "NOTE", reason.trim(), false);
        }
        audit.log(citizenId, "COMPLAINT_REOPENED", "COMPLAINT", refId, Map.of());
        sseHub.publish(refId, "REOPENED");
        return Map.of("referenceId", refId, "status", "REOPENED");
    }

    /** Latest saved status of one of THIS user's complaints (the newest one when `ref` is null). Read-only; used by the chatbot. */
    public Optional<Map<String, Object>> statusSummary(String ref, Long citizenId) {
        return jdbc.sql("""
            SELECT reference_id, status, to_char(updated_at AT TIME ZONE 'Asia/Kolkata', 'DD Mon YYYY HH24:MI') || ' IST' AS updated
            FROM complaints WHERE citizen_id = :cid AND (CAST(:ref AS TEXT) IS NULL OR reference_id = upper(CAST(:ref AS TEXT)))
            ORDER BY id DESC LIMIT 1
            """)
            .param("cid", citizenId).param("ref", ref).query().listOfRows().stream().findFirst();
    }

    /**
     * One complaint with its history, for its owner or for staff who may work on it. Everyone else gets 404 (not 403), so
     * a reference ID cannot be probed. Citizens see only public events; staff also see internal notes.
     */
    public Map<String, Object> detail(String ref, LokvantaPrincipal me) {
        var row = jdbc.sql("""
            SELECT c.id, c.reference_id, c.title, c.description, c.zone, c.ward, c.status, c.priority, c.sla_due_at, c.escalation_level,
                   c.rating, c.created_at, c.updated_at, c.citizen_id, c.officer_id, c.department_id, d.name AS department
            FROM complaints c JOIN departments d ON d.id = c.department_id WHERE c.reference_id = upper(:ref)
            """).param("ref", ref.trim()).query().listOfRows().stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));
        boolean staff = switch (me.role()) {
            case "ADMIN" -> true;
            case "SUPERVISOR" -> me.departmentId() != null && me.departmentId().equals(row.get("department_id"));
            case "OFFICER" -> me.id().equals(row.get("officer_id"));
            default -> false;
        };
        boolean owner = me.id().equals(row.get("citizen_id"));
        if (!owner && !staff) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        var history = jdbc.sql("""
            SELECT id, action, note, actor_label, is_public, created_at FROM complaint_events
            WHERE complaint_id = :id AND (:staff OR is_public) ORDER BY id
            """).param("id", row.get("id")).param("staff", staff).query().listOfRows();
        var out = new java.util.LinkedHashMap<String, Object>(row);
        out.remove("id"); out.remove("citizen_id"); out.remove("officer_id"); out.remove("department_id");
        out.put("history", history);
        return out;
    }

    private static final Set<String> EDITABLE_STATUSES = Set.of("SUBMITTED", "ASSIGNED");

    /**
     * The owner may correct title, description, zone and ward until work starts (status SUBMITTED or ASSIGNED). The UPDATE
     * is guarded by owner and status, so an officer starting work at the same moment wins and the edit gets a 409.
     */
    @Transactional
    public Map<String, Object> updateOwn(Long citizenId, String ref, String title, String description, String zone, String ward) {
        var row = jdbc.sql("SELECT id, citizen_id, status FROM complaints WHERE reference_id = upper(:ref) FOR UPDATE")
            .param("ref", ref.trim()).query().listOfRows().stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found"));
        if (!citizenId.equals(((Number) row.get("citizen_id")).longValue())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
        }
        if (!EDITABLE_STATUSES.contains((String) row.get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This complaint can no longer be edited because work has started");
        }
        int changed = jdbc.sql("""
            UPDATE complaints SET title = COALESCE(:t, title), description = COALESCE(:d, description),
                   zone = COALESCE(:z, zone), ward = COALESCE(:w, ward)
            WHERE id = :id AND citizen_id = :cid AND status IN ('SUBMITTED', 'ASSIGNED')
            """)
            .param("t", title).param("d", description).param("z", zone).param("w", ward)
            .param("id", row.get("id")).param("cid", citizenId).update();
        if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Complaint was changed by someone else; reload and try again");
        long cid = ((Number) row.get("id")).longValue();
        addEvent(cid, citizenId, "Citizen", "EDITED", "Complaint details were edited by the citizen.", true);
        // Field names only: the text itself may hold personal details.
        var fields = new java.util.ArrayList<String>();
        if (title != null) fields.add("title");
        if (description != null) fields.add("description");
        if (zone != null) fields.add("zone");
        if (ward != null) fields.add("ward");
        audit.log(citizenId, "COMPLAINT_EDITED", "COMPLAINT", ref.trim().toUpperCase(), Map.of("fields", fields));
        sseHub.publish(ref.trim().toUpperCase(), "EDITED");
        return Map.of("referenceId", ref.trim().toUpperCase(), "status", row.get("status"));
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

    public void addEvent(Long cid, Long actorId, String actorLabel, String action, String note, boolean isPublic) {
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

    /** One mail per (complaint, template); only verified addresses. shortcut: a second reopen cycle sends no second mail, so add a cycle counter to the template if that matters. */
    public void enqueueCitizenMail(Long complaintId, String template, String subject, String body) {
        jdbc.sql("""
            INSERT INTO notification_outbox (recipient_email, subject, body, complaint_id, template)
            SELECT u.email, :subj, :body, c.id, :tpl FROM complaints c JOIN users u ON u.id = c.citizen_id
            WHERE c.id = :cid AND u.email_verified
            ON CONFLICT (complaint_id, template) WHERE complaint_id IS NOT NULL DO NOTHING
            """)
            .param("tpl", template)
            .param("subj", subject)
            .param("body", body)
            .param("cid", complaintId)
            .update();
    }

    private static String defaultPublicNote(String status) {
        return switch (status) {
            case "IN_PROGRESS" -> "Work on this complaint has started.";
            case "AWAITING_INFORMATION" -> "The department is waiting for more information.";
            case "RESOLUTION_PROPOSED" -> "A fix has been proposed. Please confirm it or reopen the complaint.";
            default -> "Status updated.";
        };
    }

    private static String requestHash(SubmitReq r) {
        String canonical = String.join("\u0001", r.categoryCode(), r.zone(), r.ward(), r.title(), r.description());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Set<String> STAFF_STATUSES = Set.of("IN_PROGRESS", "AWAITING_INFORMATION", "RESOLUTION_PROPOSED");
    /** Allowed staff moves. RESOLUTION_PROPOSED has none: the citizen decides (or the sweeper auto-resolves). */
    private static final Map<String, Set<String>> STAFF_TRANSITIONS = Map.of(
        "SUBMITTED", Set.of("IN_PROGRESS"),
        "ASSIGNED", Set.of("IN_PROGRESS"),
        "REOPENED", Set.of("IN_PROGRESS"),
        "IN_PROGRESS", Set.of("AWAITING_INFORMATION", "RESOLUTION_PROPOSED"),
        "AWAITING_INFORMATION", Set.of("IN_PROGRESS")
    );
    private static final SecureRandom RNG = new SecureRandom();
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // no I, L, O, 0, 1

    private static String randomSuffix() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private record CatRow(Long id, Long departmentId, String priority, int slaHours, String deptCode) {}
}
