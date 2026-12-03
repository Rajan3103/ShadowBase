package com.shadowbase.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpRequest;

import org.junit.jupiter.api.Test;

/**
 * Every request to the backend must carry the service key, or the secured backend answers 401.
 */
class BackendAuthTest {

    @Test
    void requestsCarryTheServiceKeyHeader() {
        HttpRequest request = BackendAuth.newRequest()
                .uri(URI.create("http://localhost:8080/api/metrics/record"))
                .GET()
                .build();

        assertTrue(request.headers().firstValue(BackendAuth.HEADER).isPresent());
        // Without SHADOWBASE_SERVICE_KEY set, the shared local-development key is used
        // (the backend's default is the same value).
        if (System.getenv("SHADOWBASE_SERVICE_KEY") == null) {
            assertEquals(BackendAuth.DEV_SERVICE_KEY, request.headers().firstValue(BackendAuth.HEADER).get());
        }
    }
}
