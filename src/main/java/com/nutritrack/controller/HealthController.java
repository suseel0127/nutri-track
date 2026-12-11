package com.nutritrack.controller;

import com.nutritrack.service.ExternalFoodApiService;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GET /api/health - is the application running and can it reach the database?
 * The online API status is taken from recent requests, so this check does not use the API quota.
 * No passwords, keys or settings are shown.
 */
@RestController
public class HealthController {

    private final JdbcTemplate jdbc;
    private final ExternalFoodApiService externalApi;

    public HealthController(JdbcTemplate jdbc, ExternalFoodApiService externalApi) {
        this.jdbc = jdbc;
        this.externalApi = externalApi;
    }

    @GetMapping("/api/health")
    public ResponseEntity<Map<String, Object>> health() {
        boolean databaseUp;
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            databaseUp = true;
        } catch (Exception e) {
            databaseUp = false;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", databaseUp ? "UP" : "DOWN");
        body.put("application", "UP");
        body.put("database", databaseUp ? "UP" : "DOWN");
        body.put("onlineFoodSearch", externalApi.status());
        return ResponseEntity.status(databaseUp ? 200 : 503).body(body);
    }
}
