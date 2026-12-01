package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Orchestrates the full processing pipeline for each inbound Kafka message.
 * <p>
 * Responsibilities:
 * <ol>
 *   <li>Log the received {@link ShadowBaseMessage} with a wall-clock timestamp.</li>
 *   <li>Delegate SQL replay to {@link SqlReplayService}.</li>
 *   <li>Forward the replay result as metrics to the Spring Boot backend via HTTP.</li>
 *   <li>Report per-column usage statistics to the backend via
 *       {@code POST /api/analysis/column-usage/batch}.</li>
 * </ol>
 * <p>
 * The backend base URL is resolved from the {@code BACKEND_URL} environment variable,
 * defaulting to {@code http://localhost:8080} for local development.
 *
 * @author Rohan
 */
public class MessageProcessingService {

    private final SqlReplayService sqlReplayService;
    private final HttpClient httpClient;
    private final ColumnUsageReporter columnUsageReporter;
    private final SandboxDiscoveryService sandboxDiscoveryService;

    private final String metricsUrl;

    private static final DateTimeFormatter TIMESTAMP_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public MessageProcessingService() {
        String backendUrl = resolveEnv("BACKEND_URL", "http://localhost:8080");

        this.sqlReplayService = new SqlReplayService();
        this.httpClient = HttpClient.newHttpClient();
        this.metricsUrl = backendUrl + "/api/metrics/record";
        this.columnUsageReporter = new ColumnUsageReporter(httpClient, backendUrl);
        this.sandboxDiscoveryService = new SandboxDiscoveryService();
    }

    /**
     * Constructor used in tests to inject dependencies.
     *
     * @param sqlReplayService    the SQL replay service
     * @param httpClient          shared HTTP client
     * @param columnUsageReporter the column-usage reporter
     * @param backendUrl          backend base URL
     */
    MessageProcessingService(
            SqlReplayService sqlReplayService,
            HttpClient httpClient,
            ColumnUsageReporter columnUsageReporter,
            String backendUrl) {
        this(sqlReplayService, httpClient, columnUsageReporter, null, backendUrl);
    }

    MessageProcessingService(
            SqlReplayService sqlReplayService,
            HttpClient httpClient,
            ColumnUsageReporter columnUsageReporter,
            SandboxDiscoveryService sandboxDiscoveryService,
            String backendUrl) {
        this.sqlReplayService = sqlReplayService;
        this.httpClient = httpClient;
        this.columnUsageReporter = columnUsageReporter;
        this.sandboxDiscoveryService = sandboxDiscoveryService;
        this.metricsUrl = backendUrl + "/api/metrics/record";
    }

    /**
     * Processes a single {@link ShadowBaseMessage} end-to-end:
     * logs it, replays the SQL, reports metrics, and reports column usage.
     *
     * @param message the CDC event consumed from Kafka
     */
    public void process(ShadowBaseMessage message) {

        if ((message.getSandboxId() == null || message.getSandboxId().isBlank())
                && sandboxDiscoveryService != null) {
            sandboxDiscoveryService.discoverActiveSandboxId().ifPresent(message::setSandboxId);
        }

        String timestamp = LocalDateTime.now().format(TIMESTAMP_FMT);

        System.out.println("\n----- Message Received @ " + timestamp + " -----");
        System.out.println("ID        : " + message.getId());
        System.out.println("Sandbox ID: " + message.getSandboxId());
        System.out.println("Operation : " + message.getOperation());
        System.out.println("Table     : " + message.getTable());
        System.out.println("Data      : " + message.getData());
        System.out.println("----------------------------");

        ReplayResult result = sqlReplayService.replay(message);

        // 1. Send replay metrics to the backend
        sendMetricsToBackend(message, result);

        // 2. Send column-usage statistics to the backend
        columnUsageReporter.report(message);
    }

    /**
     * Sends the replay outcome to the backend metrics endpoint as a JSON payload.
     *
     * @param message the original CDC event
     * @param result  the outcome of the SQL replay attempt
     */
    private void sendMetricsToBackend(
            ShadowBaseMessage message,
            ReplayResult result) {

        String sqlState = "";
        if (!result.isSuccess()) {
            sqlState = (result.getSqlState() != null && !result.getSqlState().isBlank())
                    ? result.getSqlState()
                    : "REPLAY_ERROR";
        }

        String json = String.format(
                """
                {
                    "success": %s,
                    "table": "%s",
                    "operation": "%s",
                    "sqlState": "%s",
                    "message": "%s"
                }
                """,
                result.isSuccess(),
                escapeJson(message.getTable()),
                escapeJson(message.getOperation()),
                escapeJson(sqlState),
                escapeJson(
                        result.isSuccess()
                                ? "Replay successful"
                                : result.getErrorMessage()
                )
        );

        try {

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(metricsUrl))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(
                            request,
                            HttpResponse.BodyHandlers.ofString()
                    );

            System.out.println(
                    "Backend metrics response : "
                            + response.statusCode()
            );

        } catch (Exception exception) {

            System.out.println(
                    "Could not send metrics to backend: "
                            + exception.getMessage()
            );
        }
    }

    /**
     * Escapes special JSON characters in a string value.
     *
     * @param value the raw string to escape
     * @return a JSON-safe string, or empty string if {@code value} is {@code null}
     */
    private String escapeJson(String value) {

        if (value == null) {
            return "";
        }

        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private static String resolveEnv(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }
}
