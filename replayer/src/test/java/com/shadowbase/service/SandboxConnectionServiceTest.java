package com.shadowbase.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link SandboxConnectionService}.
 */
class SandboxConnectionServiceTest {

    @Test
    void shouldThrowSandboxNotFoundOn404() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/sandboxes/sb-missing/containers", exchange -> {
            exchange.sendResponseHeaders(404, 0);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SandboxConnectionService service = new SandboxConnectionService(
                    baseUrl, HttpClient.newHttpClient(),
                    "jdbc:postgresql://localhost:5432/defaultdb", "postgres", "secret", null);

            SQLException ex = assertThrows(SQLException.class, () -> service.resolveTarget("sb-missing"));
            assertTrue(ex.getMessage().contains("Sandbox not found"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldThrowSandboxDatabaseUnavailableWhenContainersStopped() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/sandboxes/sb-stopped/containers", exchange -> {
            byte[] body = """
                    [{"id":"c-1","jdbcUrl":"jdbc:postgresql://localhost:55432/shop","username":"shadow","status":"STOPPED"}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SandboxConnectionService service = new SandboxConnectionService(
                    baseUrl, HttpClient.newHttpClient(),
                    "jdbc:postgresql://localhost:5432/defaultdb", "postgres", "secret", null);

            SQLException ex = assertThrows(SQLException.class, () -> service.resolveTarget("sb-stopped"));
            assertTrue(ex.getMessage().contains("Sandbox database unavailable"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldInvalidateCachedTarget() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/sandboxes/sb-1/containers", exchange -> {
            calls.incrementAndGet();
            byte[] body = """
                    [{"id":"c-1","jdbcUrl":"jdbc:postgresql://localhost:55432/shop","username":"shadow","status":"RUNNING"}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            SandboxConnectionService service = new SandboxConnectionService(
                    baseUrl, HttpClient.newHttpClient(),
                    "jdbc:postgresql://localhost:5432/defaultdb", "postgres", "secret", null);

            service.resolveTarget("sb-1");
            service.resolveTarget("sb-1");
            assertEquals(1, calls.get());

            service.invalidate("sb-1");
            service.resolveTarget("sb-1");
            assertEquals(2, calls.get());
        } finally {
            server.stop(0);
        }
    }
}
