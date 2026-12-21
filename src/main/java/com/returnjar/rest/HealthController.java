package com.returnjar.rest;

import com.returnjar.service.HealthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/health")
public class HealthController {
    private final HealthService health;

    public HealthController(HealthService health) {
        this.health = health;
    }

    @GetMapping
    public HealthResponse health() {
        return new HealthResponse("UP");
    }

    @GetMapping("/db")
    public HealthResponse database() {
        health.checkDatabase();
        return new HealthResponse("UP");
    }

    public record HealthResponse(String status) {}
}
