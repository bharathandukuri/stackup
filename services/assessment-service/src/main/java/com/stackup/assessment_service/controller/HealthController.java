package com.stackup.assessment_service.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class HealthController {

    private final HealthEndpoint healthEndpoint;
    private final boolean showDetails;

    public HealthController(
            HealthEndpoint healthEndpoint,
            @Value("${management.endpoint.health.show-details:never}") String showDetails) {
        this.healthEndpoint = healthEndpoint;
        this.showDetails = "always".equalsIgnoreCase(showDetails);
    }

    @GetMapping("/health")
    public ResponseEntity<Object> health() {
        HealthDescriptor health = healthEndpoint.health();
        HttpStatus status = Status.UP.equals(health.getStatus())
                ? HttpStatus.OK
                : HttpStatus.SERVICE_UNAVAILABLE;

        Object body = showDetails
                ? health
                : Map.of("status", health.getStatus().getCode());

        return ResponseEntity.status(status).body(body);
    }
}
