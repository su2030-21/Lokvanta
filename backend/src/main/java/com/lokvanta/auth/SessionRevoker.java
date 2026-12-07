package com.lokvanta.auth;

import com.lokvanta.complaints.SseHub;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/** Kills every login session and live SSE stream of a user (deactivation, role change, password change/reset). */
@Component
public class SessionRevoker {
    private final FindByIndexNameSessionRepository<? extends Session> sessions;
    private final SseHub sseHub;

    public SessionRevoker(FindByIndexNameSessionRepository<? extends Session> sessions, SseHub sseHub) {
        this.sessions = sessions;
        this.sseHub = sseHub;
    }

    /** Logout: the session itself is already invalidated, only the user's live SSE streams remain. */
    public void closeStreams(Long userId) {
        sseHub.closeUser(userId);
    }

    /** Sessions are indexed by principal name, which for LokvantaPrincipal is the (lower-case) email. */
    public void revoke(String email, Long userId) {
        sessions.findByPrincipalName(email).keySet().forEach(sessions::deleteById);
        sseHub.closeUser(userId);
    }
}
