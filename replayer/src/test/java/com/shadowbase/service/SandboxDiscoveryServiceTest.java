package com.shadowbase.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link SandboxDiscoveryService}.
 */
class SandboxDiscoveryServiceTest {

    @Test
    void shouldDiscoverLatestActiveSandboxAcrossUsers() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/users", exchange -> {
            byte[] body = """
                    [{"id":"user-1","emailId":"rohan@shadowbase.dev"}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/api/sandboxes/user/user-1", exchange -> {
            byte[] body = """
                    [
                      {
                        "id": "sb-stopped",
                        "status": "STOPPED",
                        "updatedAt": "2026-12-01T10:00:00",
                        "containers": []
                      },
                      {
                        "id": "sb-older",
                        "status": "READY",
                        "updatedAt": "2026-12-01T10:05:00",
                        "containers": [{"status": "RUNNING"}]
                      },
                      {
                        "id": "sb-latest",
                        "status": "READY",
                        "updatedAt": "2026-12-01T10:10:00",
                        "containers": [{"status": "RUNNING"}]
                      }
                    ]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SandboxDiscoveryService discovery = new SandboxDiscoveryService(
                    baseUrl, HttpClient.newHttpClient(), null, 5000L);

            Optional<String> sandboxId = discovery.discoverActiveSandboxId();
            assertEquals(Optional.of("sb-latest"), sandboxId);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldFallbackToDemoUserWhenUsersListIsEmpty() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/users", exchange -> {
            if ("/api/users/demo".equals(exchange.getRequestURI().getPath())) {
                byte[] body = """
                        {"id":"demo-user","emailId":"demo@shadowbase.local"}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } else {
                byte[] body = "[]".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.createContext("/api/sandboxes/user/demo-user", exchange -> {
            byte[] body = """
                    [{"id":"sb-demo","status":"READY","updatedAt":"2026-12-01T11:00:00","containers":[]}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SandboxDiscoveryService discovery = new SandboxDiscoveryService(
                    baseUrl, HttpClient.newHttpClient(), null, 5000L);

            assertEquals(Optional.of("sb-demo"), discovery.discoverActiveSandboxId());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldReturnEmptyWhenBackendUnreachable() {
        SandboxDiscoveryService discovery = new SandboxDiscoveryService(
                "http://127.0.0.1:1", HttpClient.newHttpClient(), null, 5000L);

        assertTrue(discovery.discoverActiveSandboxId().isEmpty());
    }
}
