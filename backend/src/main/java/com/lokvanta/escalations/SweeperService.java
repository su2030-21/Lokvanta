package com.lokvanta.escalations;

import com.lokvanta.complaints.SseHub;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SweeperService {
    private final JdbcClient jdbc;
    private final SseHub sseHub;

    public SweeperService(JdbcClient jdbc, SseHub sseHub) {
        this.jdbc = jdbc;
        this.sseHub = sseHub;
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void sweep() {
        Boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(904201)").query(Boolean.class).single();
        if (!Boolean.TRUE.equals(locked)) {
            return;
        }

        // Level 1 escalation on SLA breach
        var lvl1 = jdbc.sql("""
            UPDATE complaints
            SET escalation_level = 1, updated_at = now()
            WHERE resolved_at IS NULL AND paused_at IS NULL
              AND escalation_level = 0 AND sla_due_at < now()
            RETURNING reference_id
            """).query(String.class).list();
        lvl1.forEach(ref -> sseHub.publish(ref, "ESCALATED_L1"));

        // Level 2 escalation 24h post-breach
        var lvl2 = jdbc.sql("""
            UPDATE complaints
            SET escalation_level = 2, updated_at = now()
            WHERE resolved_at IS NULL AND paused_at IS NULL
              AND escalation_level = 1 AND sla_due_at < now() - interval '24 hours'
            RETURNING reference_id
            """).query(String.class).list();
        lvl2.forEach(ref -> sseHub.publish(ref, "ESCALATED_L2"));

        // Auto-resolve 7 quiet days after RESOLUTION_PROPOSED
        var autoResolved = jdbc.sql("""
            UPDATE complaints
            SET status = 'RESOLVED', resolved_at = now(), updated_at = now()
            WHERE status = 'RESOLUTION_PROPOSED' AND proposed_at < now() - interval '7 days'
            RETURNING reference_id
            """).query(String.class).list();
        autoResolved.forEach(ref -> sseHub.publish(ref, "RESOLVED"));
    }
}
