package com.lokvanta.complaints;

import com.lokvanta.common.LokvantaPrincipal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * shortcut: subscribers live in this JVM's memory, so this only works on a single server;
 * move to Postgres LISTEN/NOTIFY or Redis pub/sub before running 2+ instances.
 */
@Component
public class SseHub {
    private static final long TIMEOUT_MS = 30 * 60_000L;
    private static final int MAX_PER_USER = 5;

    private final Map<SseEmitter, LokvantaPrincipal> emitters = new ConcurrentHashMap<>();
    private final JdbcClient jdbc;

    public SseHub(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public SseEmitter subscribe(LokvantaPrincipal me) {
        // Cap streams per user so one account can't exhaust memory; the newest connection wins.
        // shortcut: evicts an arbitrary older stream, not strictly the oldest.
        var mine = emitters.entrySet().stream().filter(e -> e.getValue().id().equals(me.id())).map(Map.Entry::getKey).toList();
        if (mine.size() >= MAX_PER_USER) closeEmitter(mine.get(0));
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        emitters.put(emitter, me);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        return emitter;
    }

    /** Closes every live stream of a user (logout, deactivation, role change). */
    public void closeUser(Long userId) {
        emitters.entrySet().stream().filter(e -> e.getValue().id().equals(userId)).map(Map.Entry::getKey).toList()
            .forEach(this::closeEmitter);
    }

    private void closeEmitter(SseEmitter emitter) {
        emitters.remove(emitter);
        try {
            emitter.complete();
        } catch (RuntimeException ignored) {
            // already completed
        }
    }

    /** Sends only after the surrounding transaction commits, so rolled-back changes never reach clients. */
    public void publish(String referenceId, String status) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(referenceId, status);
                }
            });
        } else {
            send(referenceId, status);
        }
    }

    @Scheduled(fixedRate = 25_000)
    void heartbeat() {
        emitters.keySet().forEach(e -> {
            try {
                e.send(SseEmitter.event().comment("hb"));
            } catch (IOException | IllegalStateException ex) {
                emitters.remove(e);
            }
        });
    }

    private void send(String referenceId, String status) {
        if (emitters.isEmpty()) return;
        var row = jdbc.sql("SELECT citizen_id, officer_id, department_id FROM complaints WHERE reference_id = :r")
            .param("r", referenceId)
            .query()
            .listOfRows()
            .stream()
            .findFirst()
            .orElse(null);
        if (row == null) return;

        Map<String, String> payload = Map.of("referenceId", referenceId, "status", status);
        emitters.forEach((emitter, me) -> {
            if (!canSee(me, row)) return;
            try {
                emitter.send(SseEmitter.event().name("complaint-updated").data(payload));
            } catch (IOException | IllegalStateException ex) {
                emitters.remove(emitter);
            }
        });
    }

    private static boolean canSee(LokvantaPrincipal me, Map<String, Object> row) {
        return switch (me.role()) {
            case "ADMIN" -> true;
            case "SUPERVISOR" -> me.departmentId() != null && me.departmentId().equals(row.get("department_id"));
            case "OFFICER" -> me.id().equals(row.get("officer_id"));
            default -> me.id().equals(row.get("citizen_id"));
        };
    }
}
