package com.returnjar.rest;

import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.DashboardView;
import com.returnjar.model.ReturnEventView;
import com.returnjar.model.ReturnStatus;
import com.returnjar.model.ReturnView;
import com.returnjar.model.StatusUpdateRequest;
import com.returnjar.model.UpdateReturnRequest;
import com.returnjar.service.ReturnService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ReturnController {
    private final ReturnService returns;

    public ReturnController(ReturnService returns) {
        this.returns = returns;
    }

    @GetMapping("/dashboard")
    public DashboardView dashboard(Authentication authentication) {
        return returns.dashboard(authentication.getName());
    }

    @GetMapping("/returns")
    public List<ReturnView> list(
        Authentication authentication,
        @RequestParam(required = false) ReturnStatus status,
        @RequestParam(required = false) String retailer
    ) {
        return returns.list(authentication.getName(), status, retailer);
    }

    @PostMapping("/returns")
    public ReturnView create(Authentication authentication, @Valid @RequestBody CreateReturnRequest request) {
        return returns.create(authentication.getName(), request);
    }

    @GetMapping("/returns/{id}")
    public ReturnView get(Authentication authentication, @PathVariable UUID id) {
        return returns.get(authentication.getName(), id);
    }

    @GetMapping("/returns/{id}/events")
    public List<ReturnEventView> events(Authentication authentication, @PathVariable UUID id) {
        return returns.events(authentication.getName(), id);
    }

    @PatchMapping("/returns/{id}")
    public ReturnView update(
        Authentication authentication,
        @PathVariable UUID id,
        @Valid @RequestBody UpdateReturnRequest request
    ) {
        return returns.update(authentication.getName(), id, request);
    }

    @PatchMapping("/returns/{id}/status")
    public ReturnView updateStatus(
        Authentication authentication,
        @PathVariable UUID id,
        @Valid @RequestBody StatusUpdateRequest request
    ) {
        return returns.updateStatus(authentication.getName(), id, request.status(),
            request.expectedVersion(), request.note());
    }
}
