package com.shadowbase.backend.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Health check REST endpoint for system liveness and frontend status indicators.
 */
@RestController
@RequestMapping("/api/health")
@Tag(name = "Health", description = "Service health and liveness status")
public class HealthController {

    /**
     * Returns the service health status.
     *
     * @return 200 OK with {@code { "status": "UP" }}
     */
    @GetMapping
    @Operation(summary = "Health Check", description = "Returns operational health status for frontend status indicator")
    @ApiResponse(responseCode = "200", description = "Service is operational")
    public ResponseEntity<Map<String, String>> getHealth() {
        return ResponseEntity.ok(Map.of("status", "UP"));
    }
}
