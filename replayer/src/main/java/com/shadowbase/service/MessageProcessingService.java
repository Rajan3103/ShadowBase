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
 * </ol>
 *
 * @author Rohan
 */
public class MessageProcessingService {

    private final SqlReplayService sqlReplayService;

    private final HttpClient httpClient;

    private static final String METRICS_URL =
            "http://localhost:8080/api/metrics/record";

    private static final DateTimeFormatter TIMESTAMP_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public MessageProcessingService() {
        sqlReplayService = new SqlReplayService();
        httpClient = HttpClient.newHttpClient();
    }

    /**
     * Processes a single {@link ShadowBaseMessage} end-to-end:
     * logs it, replays the SQL, and reports the outcome to the backend.
     *
     * @param message the CDC event consumed from Kafka
     */
    public void process(ShadowBaseMessage message) {

        String timestamp = LocalDateTime.now().format(TIMESTAMP_FMT);

        System.out.println("\n----- Message Received @ " + timestamp + " -----");
        System.out.println("ID        : " + message.getId());
        System.out.println("Sandbox ID: " + message.getSandboxId());
        System.out.println("Operation : " + message.getOperation());
        System.out.println("Table     : " + message.getTable());
        System.out.println("Data      : " + message.getData());
        System.out.println("----------------------------");

        ReplayResult result = sqlReplayService.replay(message);

        sendMetricsToBackend(message, result);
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
                result.isSuccess() ? "" : "REPLAY_ERROR",
                escapeJson(
                        result.isSuccess()
                                ? "Replay successful"
                                : result.getErrorMessage()
                )
        );

        try {

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(METRICS_URL))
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
}
