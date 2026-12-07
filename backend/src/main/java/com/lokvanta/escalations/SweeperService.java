package com.lokvanta.escalations;

import com.lokvanta.common.AuditService;
import com.lokvanta.complaints.ComplaintService;
import com.lokvanta.complaints.SseHub;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Background housekeeping. Every row is locked (SKIP LOCKED), changed with a status guard, and leaves a public timeline event
 * plus an audit row, so the sweeper cannot race the citizen/staff paths or change anything silently.
 */
@Service
public class SweeperService {
    private static final int BATCH = 200;

    private final JdbcClient jdbc;
    private final SseHub sseHub;
    private final ComplaintService complaints;
    private final AuditService audit;

    public SweeperService(JdbcClient jdbc, SseHub sseHub, ComplaintService complaints, AuditService audit) {
        this.jdbc = jdbc;
        this.sseHub = sseHub;
        this.complaints = complaints;
        this.audit = audit;
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void sweep() {
        Boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(904201)").query(Boolean.class).single();
        if (!Boolean.TRUE.equals(locked)) {
            return;
        }

        escalate(1, "sla_due_at < now()");
        escalate(2, "sla_due_at < now() - interval '24 hours'");
        autoResolveQuietProposals();
        assignUnassigned();
        jdbc.sql("DELETE FROM idempotency_keys WHERE created_at < now() - interval '48 hours'").update();
        jdbc.sql("DELETE FROM notification_outbox WHERE status = 'SENT' AND sent_at < now() - interval '30 days'").update();
        jdbc.sql("DELETE FROM account_tokens WHERE expires_at < now() - interval '7 days'").update();
    }

    /** `breach` is a trusted constant, never user input. */
    private void escalate(int toLevel, String breach) {
        for (var row : lock("""
                SELECT id, reference_id FROM complaints
                WHERE resolved_at IS NULL AND paused_at IS NULL AND escalation_level = %d AND %s
                """.formatted(toLevel - 1, breach))) {
            Long id = ((Number) row.get("id")).longValue();
            String ref = (String) row.get("reference_id");
            int changed = jdbc.sql("UPDATE complaints SET escalation_level = :to WHERE id = :id AND escalation_level = :from")
                .param("to", toLevel).param("from", toLevel - 1).param("id", id).update();
            if (changed == 0) continue;
            complaints.addEvent(id, null, "System", "ESCALATED_L" + toLevel,
                "The service deadline was missed; the complaint was escalated to level " + toLevel + ".", true);
            audit.log(null, "ESCALATED", "COMPLAINT", ref, Map.of("level", toLevel));
            sseHub.publish(ref, "ESCALATED_L" + toLevel);
        }
    }

    /** Auto-resolve 7 quiet days after RESOLUTION_PROPOSED. */
    private void autoResolveQuietProposals() {
        for (var row : lock("""
                SELECT id, reference_id FROM complaints
                WHERE status = 'RESOLUTION_PROPOSED' AND proposed_at < now() - interval '7 days'
                """)) {
            Long id = ((Number) row.get("id")).longValue();
            String ref = (String) row.get("reference_id");
            int changed = jdbc.sql("UPDATE complaints SET status = 'RESOLVED', resolved_at = now() WHERE id = :id AND status = 'RESOLUTION_PROPOSED'")
                .param("id", id).update();
            if (changed == 0) continue;
            complaints.addEvent(id, null, "System", "AUTO_RESOLVED", "Closed automatically after 7 days without a response.", true);
            complaints.enqueueCitizenMail(id, "AUTO_CLOSED", "Complaint " + ref + " closed", "No response was received to the proposed fix, so the complaint was closed.");
            audit.log(null, "AUTO_RESOLVED", "COMPLAINT", ref, Map.of());
            sseHub.publish(ref, "RESOLVED");
        }
    }

    /** Complaints filed while a department had no officer (or all were busy) are picked up once an officer exists. */
    private void assignUnassigned() {
        for (var row : lock("SELECT id, reference_id, department_id FROM complaints WHERE status = 'SUBMITTED' AND officer_id IS NULL")) {
            Long id = ((Number) row.get("id")).longValue();
            String ref = (String) row.get("reference_id");
            Long officerId = complaints.pickOfficer(((Number) row.get("department_id")).longValue());
            if (officerId == null) continue;
            int changed = jdbc.sql("UPDATE complaints SET officer_id = :o, status = 'ASSIGNED' WHERE id = :id AND status = 'SUBMITTED' AND officer_id IS NULL")
                .param("o", officerId).param("id", id).update();
            if (changed == 0) continue;
            complaints.addEvent(id, null, "System Router", "ASSIGNED", "Assigned to a department officer.", true);
            audit.log(null, "AUTO_ASSIGNED", "COMPLAINT", ref, Map.of("officerId", officerId));
            sseHub.publish(ref, "ASSIGNED");
        }
    }

    private List<Map<String, Object>> lock(String select) {
        return jdbc.sql(select + " LIMIT " + BATCH + " FOR UPDATE SKIP LOCKED").query().listOfRows();
    }
}
