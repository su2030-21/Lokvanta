package com.lokvanta.knowledge;

import com.lokvanta.common.LokvantaPrincipal;
import com.lokvanta.complaints.ComplaintService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Answers questions from the knowledge base only (no language model). It is read-only: it never writes to the database
 * and never says a change was made. Complaint details are read through ComplaintService after an ownership check.
 */
@Service
public class ChatService {
    private static final int MAX_ANSWER_CHARS = 700;

    private static final Map<String, String> KN_STATUS = Map.of(
        "SUBMITTED", "ಸಲ್ಲಿಸಲಾಗಿದೆ", "ASSIGNED", "ನಿಯೋಜಿಸಲಾಗಿದೆ", "IN_PROGRESS", "ಪ್ರಗತಿಯಲ್ಲಿದೆ",
        "AWAITING_INFORMATION", "ಮಾಹಿತಿಗಾಗಿ ಕಾಯಲಾಗುತ್ತಿದೆ", "RESOLUTION_PROPOSED", "ಪರಿಹಾರ ಸೂಚಿಸಲಾಗಿದೆ",
        "RESOLVED", "ಪರಿಹರಿಸಲಾಗಿದೆ", "REOPENED", "ಮರು ತೆರೆಯಲಾಗಿದೆ");

    private final KnowledgeService knowledge;
    private final ComplaintService complaints;

    public ChatService(KnowledgeService knowledge, ComplaintService complaints) {
        this.knowledge = knowledge;
        this.complaints = complaints;
    }

    /** `language` is "en", "kn" or "auto". `me` is null for anonymous visitors. */
    public Map<String, Object> reply(String message, String language, LokvantaPrincipal me) {
        String lang = "en".equals(language) || "kn".equals(language) ? language : ChatText.detectLanguage(message);
        boolean kn = "kn".equals(lang);
        var out = new LinkedHashMap<String, Object>();
        out.put("language", lang);

        if (ChatText.asksForStatus(message)) {
            return complaintStatus(message, kn, me, out);
        }

        List<KnowledgeService.Item> hits = knowledge.search(message, lang, 3);
        if (hits.isEmpty()) {
            out.put("reply", kn
                ? "ಕ್ಷಮಿಸಿ, ಈ ಪ್ರಶ್ನೆಗೆ ವಿಶ್ವಾಸಾರ್ಹ ಮಾಹಿತಿ ನನ್ನ ಬಳಿ ಇಲ್ಲ. ದಯವಿಟ್ಟು ದೂರು ಸಲ್ಲಿಸಿ ಅಥವಾ ಅಧಿಕೃತ ಜಿಬಿಎ/ಬಿಬಿಎಂಪಿ ಕಚೇರಿಯನ್ನು ಸಂಪರ್ಕಿಸಿ."
                : "Sorry, I do not have reliable information on that. Please file a complaint or contact the official GBA/BBMP office.");
            out.put("grounded", false);
            out.put("sources", List.of());
            return out;
        }
        var top = hits.get(0);
        String text = top.content().length() > MAX_ANSWER_CHARS ? top.content().substring(0, MAX_ANSWER_CHARS) + "…" : top.content();
        var notes = new ArrayList<String>();
        if (!top.language().equals(lang)) {
            notes.add(kn ? "(ಈ ಮಾಹಿತಿ ಕನ್ನಡದಲ್ಲಿ ಲಭ್ಯವಿಲ್ಲ; ಇಂಗ್ಲಿಷ್‌ನಲ್ಲಿ ತೋರಿಸಲಾಗಿದೆ.)" : "(This information is not available in English; shown in Kannada.)");
        }
        if ("UNREVIEWED".equals(top.reviewStatus())) {
            notes.add(kn ? "(ಈ ಅನುವಾದವನ್ನು ಇನ್ನೂ ಪರಿಶೀಲಿಸಲಾಗಿಲ್ಲ.)" : "(This text has not been reviewed yet.)");
        }
        out.put("reply", notes.isEmpty() ? text : text + "\n\n" + String.join(" ", notes));
        out.put("grounded", true);
        out.put("sources", hits.stream().map(this::source).toList());
        return out;
    }

    private Map<String, Object> source(KnowledgeService.Item i) {
        var m = new LinkedHashMap<String, Object>();
        m.put("id", i.id());
        m.put("title", i.title());
        m.put("url", i.sourceUrl());
        m.put("language", i.language());
        m.put("reviewStatus", i.reviewStatus());
        m.put("lastVerified", i.lastVerifiedAt());
        return m;
    }

    private Map<String, Object> complaintStatus(String message, boolean kn, LokvantaPrincipal me, Map<String, Object> out) {
        out.put("grounded", false);
        out.put("sources", List.of());
        if (me == null) {
            out.put("reply", kn ? "ನಿಮ್ಮ ದೂರಿನ ಸ್ಥಿತಿ ನೋಡಲು ದಯವಿಟ್ಟು ಮೊದಲು ಲಾಗಿನ್ ಮಾಡಿ." : "Please sign in first to see the status of your complaint.");
            return out;
        }
        String ref = ChatText.findReference(message);
        // Always re-read the saved record, and only if it belongs to this user.
        Optional<Map<String, Object>> row = complaints.statusSummary(ref, me.id());
        if (row.isEmpty()) {
            out.put("reply", kn ? "ಈ ಸಂಖ್ಯೆಯ ದೂರು ನಿಮ್ಮ ಖಾತೆಯಲ್ಲಿ ಕಂಡುಬಂದಿಲ್ಲ." : "I could not find that complaint in your account.");
            return out;
        }
        var r = row.get();
        String status = String.valueOf(r.get("status"));
        String when = String.valueOf(r.get("updated"));
        out.put("reply", kn
            ? "ದೂರು " + r.get("reference_id") + " ರ ಪ್ರಸ್ತುತ ಸ್ಥಿತಿ: " + KN_STATUS.getOrDefault(status, status) + " (ಕೊನೆಯ ಬದಲಾವಣೆ: " + when + ")."
            : "Complaint " + r.get("reference_id") + " is currently " + status.replace('_', ' ').toLowerCase() + " (last updated " + when + ").");
        out.put("complaintReference", r.get("reference_id"));
        return out;
    }
}
