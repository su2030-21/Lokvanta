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

    public ComplaintController(ComplaintService service, SseHub sseHub) {
        this.service = service;
        this.sseHub = sseHub;
    }

    public record SubmitBody(
        @NotBlank String categoryCode,
        @NotBlank @Size(max = 64) String zone,
        @NotBlank @Size(max = 120) String ward,
        @NotBlank @Size(min = 5, max = 200) String title,
        @NotBlank @Size(min = 10, max = 4000) String description
    ) {}

    public record StatusBody(@NotBlank String status, String remarks) {}
    public record AcceptBody(int rating) {}
    public record ReopenBody(String reason) {}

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

    @GetMapping("/api/v1/complaints/mine")
    public List<Map<String, Object>> mine(@AuthenticationPrincipal LokvantaPrincipal me) {
        return service.listMine(me.id());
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
        @RequestBody ReopenBody body
    ) {
        return service.citizenReopen(me.id(), referenceId, body.reason());
    }

    @GetMapping("/api/v1/staff/complaints")
    public List<Map<String, Object>> staffQueue(@AuthenticationPrincipal LokvantaPrincipal me) {
        return service.listStaffQueue(me);
    }

    @PatchMapping("/api/v1/staff/complaints/{referenceId}/status")
    public Map<String, Object> updateStatus(
        @AuthenticationPrincipal LokvantaPrincipal me,
        @PathVariable String referenceId,
        @Valid @RequestBody StatusBody body
    ) {
        return service.staffUpdateStatus(me, referenceId, body.status(), body.remarks());
    }

    @GetMapping(value = "/api/v1/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events() {
        return sseHub.subscribe();
    }
}
