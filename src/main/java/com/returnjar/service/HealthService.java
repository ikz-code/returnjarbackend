package com.returnjar.service;

import com.returnjar.data.HealthRepository;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HealthService {
    private final HealthRepository health;

    public HealthService(HealthRepository health) {
        this.health = health;
    }

    public void checkDatabase() {
        try {
            health.checkDatabaseConnection();
        } catch (DataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Database is unavailable");
        }
    }
}
