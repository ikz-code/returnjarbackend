package com.returnjar.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {
    private static final String GUIDANCE =
        "Return windows and exclusions vary by item and order. Use the deadline in your order confirmation; " +
            "this general guidance is not a verified retailer policy.";

    @GetMapping
    public List<PolicyGuidance> list() {
        return List.of(new PolicyGuidance("general", GUIDANCE, false));
    }

    @GetMapping("/{retailer}")
    public PolicyGuidance get(@PathVariable String retailer) {
        return new PolicyGuidance(retailer, GUIDANCE, false);
    }

    public record PolicyGuidance(String retailer, String guidance, boolean verified) {}
}
