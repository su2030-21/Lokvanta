package com.lokvanta.common;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final JdbcClient jdbc;

    public AuditService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void log(Long actorId, String action, String entityType, String entityId, String metadataJson) {
        jdbc.sql("""
            INSERT INTO audit_logs (actor_id, action, entity_type, entity_id, metadata)
            VALUES (:actorId, :action, :entityType, :entityId, CAST(:metadata AS jsonb))
            """)
            .param("actorId", actorId)
            .param("action", action)
            .param("entityType", entityType)
            .param("entityId", entityId)
            .param("metadata", metadataJson == null ? "{}" : metadataJson)
            .update();
    }
}
