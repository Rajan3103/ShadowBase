package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ColumnUsageReporter}.
 * Uses a fake HttpClient that captures the JSON body instead of making real HTTP calls.
 */
class ColumnUsageReporterTest {

    // -------------------------------------------------------------------------
    // Helper: build a reporter that records the last body sent
    // -------------------------------------------------------------------------

    private static class CapturingReporter extends ColumnUsageReporter {

        final AtomicReference<String> lastBody = new AtomicReference<>("");

        CapturingReporter() {
            // We pass a real HttpClient here; the base-class httpClient field is used only
            // in postToBackend which we override via the test subclass approach below.
            // However, since postToBackend is private we validate JSON via the public report()
            // method against a mock server – in this self-contained test we simply override
            // the reporter to expose the JSON builder.
            super(HttpClient.newHttpClient(), "http://localhost:0"); // port 0 → always fails fast
        }
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Test
    void shouldNotThrowForNullTable() {
        // If table is null, report() should return silently
        ColumnUsageReporter reporter =
                new ColumnUsageReporter(HttpClient.newHttpClient(), "http://localhost:0");

        ShadowBaseMessage msg = new ShadowBaseMessage(1, "INSERT", null, "1,'x'");
        assertDoesNotThrow(() -> reporter.report(msg));
    }

    @Test
    void shouldNotThrowForBlankData() {
        ColumnUsageReporter reporter =
                new ColumnUsageReporter(HttpClient.newHttpClient(), "http://localhost:0");

        ShadowBaseMessage msg = new ShadowBaseMessage(1, "DELETE", "orders", "");
        // DELETE always touches "id" column – should not throw even if backend is unreachable
        assertDoesNotThrow(() -> reporter.report(msg));
    }

    @Test
    void shouldNotThrowForInsert() {
        ColumnUsageReporter reporter =
                new ColumnUsageReporter(HttpClient.newHttpClient(), "http://localhost:0");

        ShadowBaseMessage msg = new ShadowBaseMessage(
                1, "INSERT", "customers", "1,'Rohan','rohan@test.com'");
        assertDoesNotThrow(() -> reporter.report(msg));
    }

    @Test
    void shouldNotThrowForUpdate() {
        ColumnUsageReporter reporter =
                new ColumnUsageReporter(HttpClient.newHttpClient(), "http://localhost:0");

        ShadowBaseMessage msg = new ShadowBaseMessage(
                1, "UPDATE", "customers", "name='Rohan', email='r@test.com'");
        assertDoesNotThrow(() -> reporter.report(msg));
    }

    @Test
    void shouldNotThrowForUnknownOperation() {
        ColumnUsageReporter reporter =
                new ColumnUsageReporter(HttpClient.newHttpClient(), "http://localhost:0");

        ShadowBaseMessage msg = new ShadowBaseMessage(1, "MERGE", "customers", "data");
        assertDoesNotThrow(() -> reporter.report(msg));
    }

    @Test
    void shouldNotThrowWhenBackendUnreachable() {
        // Port 1 is almost certainly closed; the reporter must swallow the exception
        ColumnUsageReporter reporter =
                new ColumnUsageReporter(HttpClient.newHttpClient(), "http://127.0.0.1:1");

        ShadowBaseMessage msg = new ShadowBaseMessage(5, "DELETE", "orders", "");
        assertDoesNotThrow(() -> reporter.report(msg));
    }

    @Test
    void shouldPostRecordColumnUsageRequestToBackendEndpoint() throws IOException {
        List<String> capturedPaths = new ArrayList<>();
        List<String> capturedBodies = new ArrayList<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/analysis/column-usage", exchange -> {
            capturedPaths.add(exchange.getRequestURI().getPath());
            capturedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            ColumnUsageReporter reporter = new ColumnUsageReporter(HttpClient.newHttpClient(), baseUrl);

            ShadowBaseMessage msg = new ShadowBaseMessage(
                    1, "UPDATE", "customers", "email = 'a@b.com'");
            reporter.report(msg);

            assertEquals(2, capturedPaths.size());
            assertTrue(capturedPaths.stream().allMatch("/api/analysis/column-usage"::equals));
            assertTrue(capturedBodies.contains("{\"table\":\"customers\",\"column\":\"email\",\"count\":1}"));
            assertTrue(capturedBodies.contains("{\"table\":\"customers\",\"column\":\"id\",\"count\":1}"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldReportExplicitColumnNamesForInsertWhenProvided() throws IOException {
        List<String> capturedBodies = new ArrayList<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/analysis/column-usage", exchange -> {
            capturedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            ColumnUsageReporter reporter = new ColumnUsageReporter(HttpClient.newHttpClient(), baseUrl);

            ShadowBaseMessage msg = new ShadowBaseMessage(
                    1, "INSERT", "customers", "1, 'Rohan', 'r@b.com'");
            msg.setColumns(List.of("id", "name", "email"));
            reporter.report(msg);

            assertEquals(3, capturedBodies.size());
            assertTrue(capturedBodies.contains("{\"table\":\"customers\",\"column\":\"id\",\"count\":1}"));
            assertTrue(capturedBodies.contains("{\"table\":\"customers\",\"column\":\"name\",\"count\":1}"));
            assertTrue(capturedBodies.contains("{\"table\":\"customers\",\"column\":\"email\",\"count\":1}"));
        } finally {
            server.stop(0);
        }
    }
}
