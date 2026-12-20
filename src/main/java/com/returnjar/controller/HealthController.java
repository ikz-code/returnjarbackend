package com.returnjar.controller;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/health")
public class HealthController {
    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public HealthResponse health() {
        return new HealthResponse("UP");
    }

    @GetMapping("/db")
    public HealthResponse database() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return new HealthResponse("UP");
        } catch (DataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Database is unavailable");
        }
    }

    public record HealthResponse(String status) {}
}
