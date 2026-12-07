package com.lokvanta.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AuditService {
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public AuditService(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Preferred: metadata is serialised by Jackson, so free text can never break the JSON. */
    public void log(Long actorId, String action, String entityType, String entityId, Map<String, ?> metadata) {
        try {
            log(actorId, action, entityType, entityId, json.writeValueAsString(metadata));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("audit metadata not serialisable", e);
        }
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
