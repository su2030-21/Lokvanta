package com.lokvanta.complaints;

import com.lokvanta.common.LokvantaPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
public class ComplaintController {
    private final ComplaintService service;
    private final SseHub sseHub;

    private final MlClient ml;

    public ComplaintController(ComplaintService service, SseHub sseHub, MlClient ml) {
        this.service = service;
        this.sseHub = sseHub;
        this.ml = ml;
    }

    public record SuggestBody(@NotBlank @Size(min = 3, max = 2000) String text) {}

    @PostMapping("/api/v1/complaints/suggest-department")
    public Map<String, Object> suggest(@Valid @RequestBody SuggestBody body) {
        return ml.suggest(body.text());
    }

    public record SubmitBody(
        @NotBlank String categoryCode,
        @NotBlank @Size(max = 64) String zone,
        @NotBlank @Size(max = 120) String ward,
        @NotBlank @Size(min = 5, max = 200) String title,
        @NotBlank @Size(min = 10, max = 4000) String description
    ) {}

    /** remarks = internal note (staff only); publicNote = text the citizen sees on the public timeline. */
    public record StatusBody(@NotBlank String status, @Size(max = 1000) String remarks, @Size(max = 500) String publicNote) {}
    public record EditBody(
        @Size(min = 5, max = 200) String title,
        @Size(min = 10, max = 4000) String description,
        @Size(min = 1, max = 64) String zone,
        @Size(min = 1, max = 120) String ward
    ) {}

    public record AcceptBody(int rating) {}
    public record ReopenBody(@Size(max = 1000) String reason) {}

    @GetMapping("/api/v1/public/track/{referenceId}")
    public Map<String, Object> track(@PathVariable String referenceId) {
        return service.trackPublic(referenceId);
    }

    @PostMapping("/api/v1/complaints")
    public ResponseEntity<Map<String, Object>> submit(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody SubmitBody body
    ) {
        var created = service.submit(
            me,
            new ComplaintService.SubmitReq(body.categoryCode(), body.zone(), body.ward(), body.title(), body.description()),
            idempotencyKey
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** Same as /mine, at the path the API documentation uses. */
    @GetMapping("/api/v1/complaints")
    public List<Map<String, Object>> list(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @RequestParam(required = false) Long before,
        @RequestParam(defaultValue = "100") int limit
    ) {
        return service.listMine(me.id(), before, limit);
    }

    /** `id` is the complaint reference ID (the public identifier). Owner or authorised staff only; everyone else gets 404. */
    @GetMapping("/api/v1/complaints/{id}")
    public Map<String, Object> detail(@AuthenticationPrincipal LokvantaPrincipal me, @PathVariable String id) {
        return service.detail(id, me);
    }

    @PutMapping("/api/v1/complaints/{id}")
    public Map<String, Object> edit(@AuthenticationPrincipal LokvantaPrincipal me, @PathVariable String id, @Valid @RequestBody EditBody body) {
        if (body.title() == null && body.description() == null && body.zone() == null && body.ward() == null) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Nothing to update");
        }
        return service.updateOwn(me.id(), id, body.title(), body.description(), body.zone(), body.ward());
    }

    /** Policy: complaints are official records and are never deleted or withdrawn by API. Documented in docs/CHATBOT.md. */
    @DeleteMapping("/api/v1/complaints/{id}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String id) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
            "message", "Complaints are kept as official records and cannot be deleted or withdrawn. You can edit it until work starts, or contact the department."));
    }

    @GetMapping("/api/v1/complaints/mine")
    public List<Map<String, Object>> mine(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @RequestParam(required = false) Long before,
        @RequestParam(defaultValue = "100") int limit
    ) {
        return service.listMine(me.id(), before, limit);
    }

    @PostMapping("/api/v1/complaints/{referenceId}/accept")
    public Map<String, Object> accept(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable String referenceId,
        @RequestBody AcceptBody body
    ) {
        return service.citizenAccept(me.id(), referenceId, body.rating());
    }

    @PostMapping("/api/v1/complaints/{referenceId}/reopen")
    public Map<String, Object> reopen(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable String referenceId,
        @Valid @RequestBody ReopenBody body
    ) {
        return service.citizenReopen(me.id(), referenceId, body.reason());
    }

    @GetMapping("/api/v1/staff/complaints")
    public List<Map<String, Object>> staffQueue(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @RequestParam(defaultValue = "100") int limit
    ) {
        return service.listStaffQueue(me, limit);
    }

    @PatchMapping("/api/v1/staff/complaints/{referenceId}/status")
    public Map<String, Object> updateStatus(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable String referenceId,
        @Valid @RequestBody StatusBody body
    ) {
        return service.staffUpdateStatus(me, referenceId, body.status(), body.remarks(), body.publicNote());
    }

    /** Same transition as the PATCH route, at the documented path. Citizens get 403; the role is checked here because the path is not under /staff. */
    @PostMapping("/api/v1/complaints/{id}/status")
    public Map<String, Object> setStatus(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable String id,
        @Valid @RequestBody StatusBody body
    ) {
        if (me == null || "CITIZEN".equals(me.role())) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "Only authorised staff can change a complaint status");
        }
        return service.staffUpdateStatus(me, id, body.status(), body.remarks(), body.publicNote());
    }

    @GetMapping(value = "/api/v1/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@AuthenticationPrincipal LokvantaPrincipal me) {
        return sseHub.subscribe(me);
    }
}
