package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link MessageProcessingService}.
 */
class MessageProcessingServiceTest {

    @Test
    void shouldProcessMessageAndForwardSuccessMetricsAndColumnUsage() throws IOException {
        AtomicReference<String> capturedPath = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/metrics/record", exchange -> {
            capturedPath.set(exchange.getRequestURI().getPath());
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            capturedBody.set(new String(bytes, StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            AtomicBoolean replayCalled = new AtomicBoolean(false);
            AtomicBoolean columnUsageCalled = new AtomicBoolean(false);

            SqlReplayService stubReplayService = new SqlReplayService() {
                @Override
                public ReplayResult replay(ShadowBaseMessage message) {
                    replayCalled.set(true);
                    return ReplayResult.success("INSERT INTO customers VALUES (1, 'Rohan');");
                }
            };

            ColumnUsageReporter stubReporter = new ColumnUsageReporter(HttpClient.newHttpClient(), baseUrl) {
                @Override
                public void report(ShadowBaseMessage message) {
                    columnUsageCalled.set(true);
                }
            };

            MessageProcessingService service = new MessageProcessingService(
                    stubReplayService,
                    HttpClient.newHttpClient(),
                    stubReporter,
                    baseUrl
            );

            ShadowBaseMessage message = new ShadowBaseMessage(
                    1,
                    "INSERT",
                    "customers",
                    "1, 'Rohan'",
                    "sandbox-1"
            );

            service.process(message);

            assertTrue(replayCalled.get());
            assertTrue(columnUsageCalled.get());
            assertEquals("/api/metrics/record", capturedPath.get());
            String body = capturedBody.get();
            assertNotNull(body);
            assertTrue(body.contains("\"success\": true"));
            assertTrue(body.contains("\"table\": \"customers\""));
            assertTrue(body.contains("\"operation\": \"INSERT\""));
            assertTrue(body.contains("\"sqlState\": \"\""));
            assertTrue(body.contains("\"message\": \"Replay successful\""));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldForwardFailureMetricsWithEscapedErrorMessage() throws IOException {
        AtomicReference<String> capturedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/metrics/record", exchange -> {
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            capturedBody.set(new String(bytes, StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

            SqlReplayService stubReplayService = new SqlReplayService() {
                @Override
                public ReplayResult replay(ShadowBaseMessage message) {
                    return ReplayResult.failure(
                            "UPDATE customers SET name = 'Rohan' WHERE id = 2;",
                            "Column \"name\" does not exist\nHint: check schema"
                    );
                }
            };

            ColumnUsageReporter stubReporter = new ColumnUsageReporter(HttpClient.newHttpClient(), baseUrl) {
                @Override
                public void report(ShadowBaseMessage message) {
                    // no-op for test
                }
            };

            MessageProcessingService service = new MessageProcessingService(
                    stubReplayService,
                    HttpClient.newHttpClient(),
                    stubReporter,
                    baseUrl
            );

            ShadowBaseMessage message = new ShadowBaseMessage(
                    2,
                    "UPDATE",
                    "customers",
                    "name = 'Rohan'"
            );

            service.process(message);

            String body = capturedBody.get();
            assertNotNull(body);
            assertTrue(body.contains("\"success\": false"));
            assertTrue(body.contains("\"sqlState\": \"REPLAY_ERROR\""));
            assertTrue(body.contains("Column \\\"name\\\" does not exist\\nHint: check schema"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldNotThrowWhenMetricsBackendIsUnreachable() {
        String unreachableUrl = "http://127.0.0.1:1";
        AtomicBoolean columnUsageCalled = new AtomicBoolean(false);

        SqlReplayService stubReplayService = new SqlReplayService() {
            @Override
            public ReplayResult replay(ShadowBaseMessage message) {
                return ReplayResult.success("DELETE FROM orders WHERE id = 10;");
            }
        };

        ColumnUsageReporter stubReporter = new ColumnUsageReporter(HttpClient.newHttpClient(), unreachableUrl) {
            @Override
            public void report(ShadowBaseMessage message) {
                columnUsageCalled.set(true);
            }
        };

        MessageProcessingService service = new MessageProcessingService(
                stubReplayService,
                HttpClient.newHttpClient(),
                stubReporter,
                unreachableUrl
        );

        ShadowBaseMessage message = new ShadowBaseMessage(10, "DELETE", "orders", "");

        assertDoesNotThrow(() -> service.process(message));
        assertTrue(columnUsageCalled.get());
    }

    @Test
    void shouldForwardActualSqlStateWhenProvidedByReplayResult() throws IOException {
        AtomicReference<String> capturedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/metrics/record", exchange -> {
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

            SqlReplayService stubReplayService = new SqlReplayService() {
                @Override
                public ReplayResult replay(ShadowBaseMessage message) {
                    return ReplayResult.failure(
                            "DELETE FROM orders WHERE id = 9;",
                            "relation \"orders\" does not exist",
                            "42P01"
                    );
                }
            };

            ColumnUsageReporter stubReporter = new ColumnUsageReporter(HttpClient.newHttpClient(), baseUrl) {
                @Override
                public void report(ShadowBaseMessage message) {
                }
            };

            MessageProcessingService service = new MessageProcessingService(
                    stubReplayService,
                    HttpClient.newHttpClient(),
                    stubReporter,
                    baseUrl
            );

            service.process(new ShadowBaseMessage(9, "DELETE", "orders", ""));

            String body = capturedBody.get();
            assertNotNull(body);
            assertTrue(body.contains("\"sqlState\": \"42P01\""));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldSkipControlEventsWithoutCallingSqlReplay() {
        AtomicBoolean replayCalled = new AtomicBoolean(false);
        AtomicBoolean columnUsageCalled = new AtomicBoolean(false);

        SqlReplayService stubReplayService = new SqlReplayService() {
            @Override
            public ReplayResult replay(ShadowBaseMessage message) {
                replayCalled.set(true);
                return ReplayResult.success("");
            }
        };

        ColumnUsageReporter stubReporter = new ColumnUsageReporter(HttpClient.newHttpClient(), "http://127.0.0.1:1") {
            @Override
            public void report(ShadowBaseMessage message) {
                columnUsageCalled.set(true);
            }
        };

        MessageProcessingService service = new MessageProcessingService(
                stubReplayService,
                HttpClient.newHttpClient(),
                stubReporter,
                "http://127.0.0.1:1"
        );

        ShadowBaseMessage controlEvent = new ShadowBaseMessage();
        controlEvent.setEventId("evt-ctrl-1");
        controlEvent.setEventType("SANDBOX_CREATED");
        controlEvent.setSandboxId("sb-8f32a91c");

        service.process(controlEvent);

        assertFalse(replayCalled.get());
        assertFalse(columnUsageCalled.get());
    }

    @Test
    void shouldDeduplicateEventsWithSameEventId() {
        java.util.concurrent.atomic.AtomicInteger replayCount = new java.util.concurrent.atomic.AtomicInteger(0);

        SqlReplayService stubReplayService = new SqlReplayService() {
            @Override
            public ReplayResult replay(ShadowBaseMessage message) {
                replayCount.incrementAndGet();
                return ReplayResult.success("INSERT INTO student VALUES (101, 'Test', 20);");
            }
        };

        ColumnUsageReporter stubReporter = new ColumnUsageReporter(HttpClient.newHttpClient(), "http://127.0.0.1:1") {
            @Override
            public void report(ShadowBaseMessage message) {
            }
        };

        MessageProcessingService service = new MessageProcessingService(
                stubReplayService,
                HttpClient.newHttpClient(),
                stubReporter,
                "http://127.0.0.1:1"
        );

        ShadowBaseMessage first = new ShadowBaseMessage(101, "INSERT", "student", "101, 'Test', 20", "sb-1");
        first.setEventId("evt-dup-1");
        ShadowBaseMessage duplicate = new ShadowBaseMessage(101, "INSERT", "student", "101, 'Test', 20", "sb-1");
        duplicate.setEventId("evt-dup-1");

        service.process(first);
        service.process(duplicate);

        assertEquals(1, replayCount.get());
    }
}
