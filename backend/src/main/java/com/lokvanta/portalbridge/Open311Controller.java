package com.lokvanta.portalbridge;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/open311/v2")
public class Open311Controller {
    private final JdbcClient jdbc;

    public Open311Controller(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/services.json")
    public List<Map<String, Object>> services() {
        return jdbc.sql("""
            SELECT c.code AS service_code, c.name AS service_name, d.name AS group,
                   'realtime' AS type, ARRAY['zone','ward'] AS keywords
            FROM categories c JOIN departments d ON d.id = c.department_id
            ORDER BY c.id
            """).query().listOfRows();
    }

    @GetMapping("/handoff.json")
    public Map<String, Object> handoffLinks() {
        return Map.of(
            "cpgrams", "https://pgportal.gov.in/",
            "nationalConsumerHelpline", "https://consumerhelpline.gov.in/",
            "apiSetuStatus", "Partner onboarding adapter ready"
        );
    }
}
