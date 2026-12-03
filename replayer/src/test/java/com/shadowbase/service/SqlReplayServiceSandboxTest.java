package com.shadowbase.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for sandbox JDBC target resolution in {@link SqlReplayService}.
 */
class SqlReplayServiceSandboxTest {

    @Test
    void shouldResolveRunningContainerFromBackend() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/sandboxes/sb-1/containers", exchange -> {
            byte[] body = """
                    [
                      {
                        "id": "c-1",
                        "jdbcUrl": "jdbc:postgresql://localhost:55432/shop",
                        "username": "shadow",
                        "status": "RUNNING"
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
            String backendUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SqlReplayService service = new SqlReplayService(
                    backendUrl,
                    HttpClient.newHttpClient(),
                    "jdbc:postgresql://localhost:5432/defaultdb",
                    "postgres",
                    "secret"
            );

            SqlReplayService.DbTarget target = service.resolveTarget("sb-1");
            assertEquals("jdbc:postgresql://localhost:55432/shop", target.jdbcUrl());
            assertEquals("shadow", target.username());
            assertEquals("secret", target.password());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldFallbackToDefaultDbWhenSandboxAbsentOrBackendUnreachable() throws Exception {
        SqlReplayService service = new SqlReplayService(
                "http://127.0.0.1:1",
                HttpClient.newHttpClient(),
                "jdbc:postgresql://localhost:5432/defaultdb",
                "postgres",
                "secret"
        );

        SqlReplayService.DbTarget blankTarget = service.resolveTarget(null);
        assertEquals("jdbc:postgresql://localhost:5432/defaultdb", blankTarget.jdbcUrl());

        SqlReplayService.DbTarget fallbackTarget = service.resolveTarget("sb-missing");
        assertEquals("jdbc:postgresql://localhost:5432/defaultdb", fallbackTarget.jdbcUrl());
        assertEquals("postgres", fallbackTarget.username());
    }

    @Test
    void shouldAutoDiscoverSandboxWhenSandboxIdIsBlank() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/users", exchange -> {
            byte[] body = "[{\"id\":\"u-1\"}]".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/api/sandboxes/user/u-1", exchange -> {
            byte[] body = """
                    [{"id":"sb-auto","status":"READY","containers":[{"status":"RUNNING"}]}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/api/sandboxes/sb-auto/containers", exchange -> {
            byte[] body = """
                    [{"id":"c-1","jdbcUrl":"jdbc:postgresql://localhost:55999/auto","username":"shadow","status":"RUNNING"}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            String backendUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SandboxDiscoveryService discovery = new SandboxDiscoveryService(
                    backendUrl, HttpClient.newHttpClient(), null, 5000L);
            SqlReplayService service = new SqlReplayService(
                    backendUrl,
                    HttpClient.newHttpClient(),
                    "jdbc:postgresql://localhost:5432/defaultdb",
                    "postgres",
                    "secret",
                    discovery
            );

            SqlReplayService.DbTarget target = service.resolveTarget(null);
            assertEquals("jdbc:postgresql://localhost:55999/auto", target.jdbcUrl());
            assertEquals("shadow", target.username());
        } finally {
            server.stop(0);
        }
    }
}
