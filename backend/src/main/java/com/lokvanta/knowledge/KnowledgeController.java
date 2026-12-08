package com.lokvanta.knowledge;

import com.lokvanta.common.LokvantaPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class KnowledgeController {
    private final ChatService chat;
    private final KnowledgeService knowledge;

    public KnowledgeController(ChatService chat, KnowledgeService knowledge) {
        this.chat = chat;
        this.knowledge = knowledge;
    }

    public record ChatBody(
        @NotBlank @Size(min = 2, max = 500) String message,
        @Pattern(regexp = "en|kn|auto") String language
    ) {}

    /** Anonymous visitors get public answers; complaint status needs a signed-in owner. */
    @PostMapping("/api/v1/chat/messages")
    public Map<String, Object> message(@AuthenticationPrincipal LokvantaPrincipal me, @Valid @RequestBody ChatBody body) {
        return chat.reply(body.message(), body.language() == null ? "auto" : body.language(), me);
    }

    @GetMapping("/api/v1/knowledge/search")
    public List<KnowledgeService.Item> search(
        @RequestParam @Size(min = 2, max = 200) String q,
        @RequestParam(defaultValue = "en") @Pattern(regexp = "en|kn") String lang,
        @RequestParam(defaultValue = "5") int limit
    ) {
        return knowledge.search(q, lang, limit);
    }

    // ---- admin (ADMIN role is enforced in SecurityConfig for /api/v1/admin/**) ----

    public record SourceBody(
        @NotBlank @Pattern(regexp = "https://.{4,500}") String url,
        @NotBlank @Size(max = 80) String groupKey,
        @NotBlank @Pattern(regexp = "en|kn") String language,
        boolean enabled
    ) {}

    @PostMapping("/api/v1/admin/knowledge/sources")
    public Map<String, Object> addSource(@AuthenticationPrincipal LokvantaPrincipal me, @Valid @RequestBody SourceBody b) {
        return knowledge.addSource(me.id(), b.url(), b.groupKey(), b.language(), b.enabled());
    }

    @GetMapping("/api/v1/admin/knowledge/pending")
    public List<Map<String, Object>> pending() {
        return knowledge.pending();
    }

    public record ApproveBody(@Pattern(regexp = "APPROVED|UNREVIEWED") String reviewStatus) {}

    @PostMapping("/api/v1/admin/knowledge/pending/{id}/approve")
    public Map<String, Object> approve(@AuthenticationPrincipal LokvantaPrincipal me, @PathVariable long id, @Valid @RequestBody ApproveBody b) {
        return knowledge.approve(me.id(), id, b.reviewStatus() == null ? "UNREVIEWED" : b.reviewStatus());
    }

    @PostMapping("/api/v1/admin/knowledge/pending/{id}/reject")
    public Map<String, Object> reject(@AuthenticationPrincipal LokvantaPrincipal me, @PathVariable long id) {
        return knowledge.reject(me.id(), id);
    }

    @PostMapping("/api/v1/admin/knowledge/items/{id}/rollback")
    public Map<String, Object> rollback(@AuthenticationPrincipal LokvantaPrincipal me, @PathVariable long id) {
        return knowledge.rollback(me.id(), id);
    }
}
