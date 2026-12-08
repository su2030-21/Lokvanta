package com.lokvanta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lokvanta.auth.AuthController;
import com.lokvanta.common.LokvantaPrincipal;
import com.lokvanta.complaints.ComplaintService;
import com.lokvanta.escalations.SweeperService;
import com.lokvanta.knowledge.ChatService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Runs the real migrations and SQL on a throw-away Postgres. Skipped automatically when Docker is not running. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ComplaintFlowTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("lokvanta.internal-ml-key", () -> "test-key-0123456789");
    }

    @Autowired JdbcClient jdbc;
    @Autowired ComplaintService complaints;
    @Autowired SweeperService sweeper;
    @Autowired AuthController auth;
    @Autowired ChatService chat;

    private LokvantaPrincipal user(String role, String deptCode) {
        String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@test.local";
        Long deptId = deptCode == null ? null
            : jdbc.sql("SELECT id FROM departments WHERE code = :c").param("c", deptCode).query(Long.class).single();
        Long id = jdbc.sql("""
            INSERT INTO users (name, email, password_hash, role, department_id, email_verified)
            VALUES (:n, :e, 'x', :r, :d, TRUE) RETURNING id
            """)
            .param("n", "Test " + role).param("e", email).param("r", role).param("d", deptId)
            .query(Long.class).single();
        return new LokvantaPrincipal(id, email, "Test " + role, role, deptId);
    }

    private String submit(LokvantaPrincipal citizen, String category, String key, String title) {
        var req = new ComplaintService.SubmitReq(category, "South", "Ward 1", title, "A long enough description of the problem.");
        return (String) complaints.submit(citizen, req, key).get("reference_id");
    }

    private LokvantaPrincipal officerOf(String ref) {
        Long id = jdbc.sql("SELECT officer_id FROM complaints WHERE reference_id = :r").param("r", ref).query(Long.class).single();
        return new LokvantaPrincipal(id, "o@test.local", "Officer", "OFFICER", null);
    }

    private String status(String ref) {
        return jdbc.sql("SELECT status FROM complaints WHERE reference_id = :r").param("r", ref).query(String.class).single();
    }

    private static void assertStatus(HttpStatus expected, Runnable action) {
        var ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(expected.value(), ex.getStatusCode().value());
    }

    @Test
    void sameIdempotencyKeyReturnsTheSameComplaintAndADifferentBodyIsRejected() {
        var citizen = user("CITIZEN", null);
        user("OFFICER", "ELC");
        String key = UUID.randomUUID().toString();
        String first = submit(citizen, "electrical", key, "Streetlight is out");
        assertEquals(first, submit(citizen, "electrical", key, "Streetlight is out"));
        assertStatus(HttpStatus.UNPROCESSABLE_ENTITY, () -> submit(citizen, "electrical", key, "A different complaint"));
        // another user may reuse the same key string
        assertTrue(!first.equals(submit(user("CITIZEN", null), "electrical", key, "Streetlight is out")));
    }

    @Test
    void staffCanOnlyWalkTheAllowedTransitionsAndInternalNotesStayPrivate() {
        var citizen = user("CITIZEN", null);
        user("OFFICER", "ELC");
        String ref = submit(citizen, "electrical", null, "Streetlight is out");
        var officer = officerOf(ref);

        assertStatus(HttpStatus.CONFLICT, () -> complaints.staffUpdateStatus(officer, ref, "RESOLUTION_PROPOSED", null, null));
        complaints.staffUpdateStatus(officer, ref, "IN_PROGRESS", "internal only", null);
        complaints.staffUpdateStatus(officer, ref, "AWAITING_INFORMATION", null, "Need a photo");
        assertStatus(HttpStatus.CONFLICT, () -> complaints.staffUpdateStatus(officer, ref, "AWAITING_INFORMATION", null, null));
        complaints.staffUpdateStatus(officer, ref, "IN_PROGRESS", null, null);
        assertNull(jdbc.sql("SELECT paused_at FROM complaints WHERE reference_id = :r").param("r", ref)
            .query(java.sql.Timestamp.class).single());

        var timeline = (List<?>) complaints.trackPublic(ref).get("timeline");
        assertTrue(timeline.stream().noneMatch(e -> String.valueOf(e).contains("internal only")));
    }

    @Test
    void acceptIsOneShotAndReopenClearsTheRating() {
        var citizen = user("CITIZEN", null);
        user("OFFICER", "ELC");
        String ref = submit(citizen, "electrical", null, "Streetlight is out");
        var officer = officerOf(ref);

        assertStatus(HttpStatus.CONFLICT, () -> complaints.citizenReopen(citizen.id(), ref, "too early"));
        complaints.staffUpdateStatus(officer, ref, "IN_PROGRESS", null, null);
        complaints.staffUpdateStatus(officer, ref, "RESOLUTION_PROPOSED", null, null);
        complaints.citizenAccept(citizen.id(), ref, 4);
        assertEquals("RESOLVED", status(ref));
        assertStatus(HttpStatus.CONFLICT, () -> complaints.citizenAccept(citizen.id(), ref, 5));

        complaints.citizenReopen(citizen.id(), ref, "Light is out again");
        assertEquals("REOPENED", status(ref));
        assertNull(jdbc.sql("SELECT rating FROM complaints WHERE reference_id = :r").param("r", ref)
            .query(Integer.class).optional().orElse(null));
        complaints.staffUpdateStatus(officer, ref, "IN_PROGRESS", null, null);
    }

    @Test
    void sweeperAutoResolvesEscalatesAndAssignsLeavingAnAuditTrail() {
        var citizen = user("CITIZEN", null);
        user("OFFICER", "ELC");
        String quiet = submit(citizen, "electrical", null, "Streetlight is out");
        var officer = officerOf(quiet);
        complaints.staffUpdateStatus(officer, quiet, "IN_PROGRESS", null, null);
        complaints.staffUpdateStatus(officer, quiet, "RESOLUTION_PROPOSED", null, null);
        jdbc.sql("UPDATE complaints SET proposed_at = now() - interval '8 days' WHERE reference_id = :r").param("r", quiet).update();

        String late = submit(citizen, "electrical", null, "Another broken streetlight");
        jdbc.sql("UPDATE complaints SET sla_due_at = now() - interval '1 hour' WHERE reference_id = :r").param("r", late).update();

        // forestry has no officer yet, so this complaint is filed unassigned
        String unassigned = submit(citizen, "forest", null, "Fallen tree on the road");
        assertEquals("SUBMITTED", status(unassigned));
        user("OFFICER", "FOR");

        sweeper.sweep();

        assertEquals("RESOLVED", status(quiet));
        assertEquals(1, jdbc.sql("SELECT escalation_level FROM complaints WHERE reference_id = :r").param("r", late)
            .query(Integer.class).single());
        assertEquals("ASSIGNED", status(unassigned));
        Integer audits = jdbc.sql("""
            SELECT COUNT(*) FROM audit_logs
            WHERE entity_id IN (:a, :b, :c) AND action IN ('AUTO_RESOLVED', 'ESCALATED', 'AUTO_ASSIGNED')
            """)
            .param("a", quiet).param("b", late).param("c", unassigned).query(Integer.class).single();
        assertEquals(3, audits);
    }

    @Test
    void fiveWrongPasswordsLockTheAccount() {
        String email = "lock-" + UUID.randomUUID() + "@test.local";
        auth.register(new AuthController.RegisterReq("Lock Test", email, null, "a-long-enough-password", true));
        var request = new MockHttpServletRequest();
        for (int i = 0; i < 5; i++) {
            assertStatus(HttpStatus.UNAUTHORIZED,
                () -> auth.login(new AuthController.LoginReq(email, "wrong-password-" + UUID.randomUUID()), request));
        }
        Map<String, Object> row = jdbc.sql("SELECT failed_attempts, locked_until FROM users WHERE email = :e")
            .param("e", email).query().singleRow();
        assertEquals(5, ((Number) row.get("failed_attempts")).intValue());
        assertNotNull(row.get("locked_until"));
    }

    @Test
    void resetTokenWorksOnceAndLeavesAMailInTheOutbox() {
        String email = "reset-" + UUID.randomUUID() + "@test.local";
        auth.register(new AuthController.RegisterReq("Reset Test", email, null, "a-long-enough-password", true));
        auth.forgotPassword(new AuthController.ForgotReq(email));
        String body = jdbc.sql("SELECT body FROM notification_outbox WHERE recipient_email = :e AND subject LIKE 'Reset%'")
            .param("e", email).query(String.class).single();
        String token = body.substring(body.indexOf("token=") + 6);
        auth.resetPassword(new AuthController.ResetReq(token, "another-long-password"));
        assertStatus(HttpStatus.BAD_REQUEST, () -> auth.resetPassword(new AuthController.ResetReq(token, "yet-another-long-password")));
    }

    @Test
    void chatAnswersWithCitationsInBothLanguagesAndFallsBackWhenUnsure() {
        var en = chat.reply("How do I file a complaint?", "en", null);
        assertEquals(true, en.get("grounded"));
        assertTrue(!((List<?>) en.get("sources")).isEmpty());
        var kn = chat.reply("ದೂರು ಸಲ್ಲಿಸುವುದು ಹೇಗೆ", "auto", null);
        assertEquals("kn", kn.get("language"));
        var none = chat.reply("zzqx wibble flurb", "en", null);
        assertEquals(false, none.get("grounded"));
    }

    @Test
    void chatNeverRevealsAnotherUsersComplaintAndAnonymousGetsNoStatus() {
        var owner = user("CITIZEN", null);
        user("OFFICER", "ELC");
        String ref = submit(owner, "electrical", null, "Streetlight is out");
        String asked = "status of my complaint " + ref;
        var other = chat.reply(asked, "en", user("CITIZEN", null));
        assertTrue(!String.valueOf(other).contains("SUBMITTED"));
        assertTrue(!String.valueOf(chat.reply(asked, "en", null)).contains("SUBMITTED"));
        assertTrue(String.valueOf(chat.reply(asked, "en", owner)).contains("SUBMITTED"));
    }

    @Test
    void ownerEditsUntilWorkStartsOthersGetNotFoundAndEveryEditIsAudited() {
        var owner = user("CITIZEN", null);
        user("OFFICER", "ELC");
        String ref = submit(owner, "electrical", null, "Streetlight is out");
        var stranger = user("CITIZEN", null);

        assertStatus(HttpStatus.NOT_FOUND, () -> complaints.detail(ref, stranger));
        assertStatus(HttpStatus.NOT_FOUND, () -> complaints.updateOwn(stranger.id(), ref, "hijack", null, null, null));
        complaints.updateOwn(owner.id(), ref, "Streetlight is out near the park", null, null, null);
        assertEquals("Streetlight is out near the park", complaints.detail(ref, owner).get("title"));

        complaints.staffUpdateStatus(officerOf(ref), ref, "IN_PROGRESS", null, null);
        assertStatus(HttpStatus.CONFLICT, () -> complaints.updateOwn(owner.id(), ref, "too late", null, null, null));
        assertEquals(1, jdbc.sql("SELECT COUNT(*) FROM audit_logs WHERE entity_id = :r AND action = 'COMPLAINT_EDITED'")
            .param("r", ref).query(Integer.class).single());
    }
}
