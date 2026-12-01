package com.shadowbase.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shadowbase.model.ShadowBaseMessage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Replays database change events (INSERT / UPDATE / DELETE) captured from Kafka
 * against the target ShadowBase sandbox PostgreSQL database.
 * <p>
 * Database connection parameters are resolved from environment variables first,
 * falling back to safe defaults for local development.
 * <p>
 * Each replay attempt is recorded in {@link ReplayMetrics} for observability.
 *
 * @author Rohan
 */
public class SqlReplayService {

    private final ReplayMetrics metrics;

    private final String databaseUrl;
    private final String databaseUser;
    private final String databasePassword;
    private final String backendUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final SandboxDiscoveryService sandboxDiscoveryService;
    private final Map<String, DbTarget> sandboxTargetCache = new ConcurrentHashMap<>();

    record DbTarget(String jdbcUrl, String username, String password) {}

    public SqlReplayService() {
        this(
                getEnvironmentVariable("BACKEND_URL", "http://localhost:8080"),
                HttpClient.newHttpClient(),
                getEnvironmentVariable("SHADOWBASE_DB_URL", "jdbc:postgresql://localhost:5432/shadowbase"),
                getEnvironmentVariable("SHADOWBASE_DB_USER", "postgres"),
                getEnvironmentVariable("SHADOWBASE_DB_PASSWORD", "postgres"),
                new SandboxDiscoveryService()
        );
    }

    SqlReplayService(
            String backendUrl,
            HttpClient httpClient,
            String databaseUrl,
            String databaseUser,
            String databasePassword) {
        this(backendUrl, httpClient, databaseUrl, databaseUser, databasePassword, null);
    }

    SqlReplayService(
            String backendUrl,
            HttpClient httpClient,
            String databaseUrl,
            String databaseUser,
            String databasePassword,
            SandboxDiscoveryService sandboxDiscoveryService) {
        this.metrics = new ReplayMetrics();
        this.backendUrl = backendUrl;
        this.httpClient = httpClient;
        this.objectMapper = new ObjectMapper();
        this.databaseUrl = databaseUrl;
        this.databaseUser = databaseUser;
        this.databasePassword = databasePassword;
        this.sandboxDiscoveryService = sandboxDiscoveryService;
    }

    /**
     * Replays a single CDC event against the sandbox database.
     * <p>
     * Builds the SQL statement from the message, executes it, and returns
     * a {@link ReplayResult} indicating success or failure.
     *
     * @param message the CDC event to replay
     * @return a {@link ReplayResult} with the outcome and executed SQL
     */
    public ReplayResult replay(ShadowBaseMessage message) {

        String sql;

        try {
            sql = buildSql(message);
        } catch (IllegalArgumentException e) {
            metrics.recordFailure();
            System.out.println("\n[Replay] Skipped - " + e.getMessage());
            return ReplayResult.failure(null, e.getMessage());
        }

        System.out.println();
        System.out.println("----- SQL Replay -----");
        System.out.println("ID        : " + message.getId());
        System.out.println("Operation : " + message.getOperation());
        System.out.println("Table     : " + message.getTable());
        System.out.println("Executing : " + sql);

        DbTarget target = resolveTarget(message.getSandboxId());

        try (
                Connection connection = DriverManager.getConnection(
                        target.jdbcUrl(),
                        target.username(),
                        target.password()
                );

                Statement statement = connection.createStatement()
        ) {

            statement.executeUpdate(sql);

            metrics.recordSuccess();

            System.out.println("Replay status : SUCCESS");

            ReplayResult result = ReplayResult.success(sql);

            printMetrics();

            return result;

        } catch (SQLException exception) {

            metrics.recordFailure();

            System.out.println("Replay status : FAILED");
            System.out.println("Error         : " + exception.getMessage());
            System.out.println("SQL State     : " + exception.getSQLState());

            ReplayResult result = ReplayResult.failure(
                    sql,
                    exception.getMessage(),
                    exception.getSQLState()
            );

            printMetrics();

            return result;
        }
    }

    /**
     * Builds a SQL statement from the given CDC message based on the operation type.
     * <p>
     * Supported operations: {@code INSERT}, {@code UPDATE}, {@code DELETE}.
     *
     * @param message the source CDC event
     * @return a ready-to-execute SQL string
     * @throws IllegalArgumentException if the operation is null or unsupported
     */
    private String buildSql(ShadowBaseMessage message) {

        if (message.getOperation() == null || message.getOperation().isBlank()) {
            throw new IllegalArgumentException("Operation cannot be null or blank");
        }

        if (message.getTable() == null || message.getTable().isBlank()) {
            throw new IllegalArgumentException("Table name cannot be null or blank");
        }

        String operation = message.getOperation().toUpperCase().trim();

        return switch (operation) {

            case "INSERT" ->
                    buildInsertSql(message);

            case "UPDATE" ->
                    buildUpdateSql(message);

            case "DELETE" ->
                    buildDeleteSql(message);

            default ->
                    throw new IllegalArgumentException(
                            "Unsupported operation: '" + operation
                                    + "'. Expected INSERT, UPDATE, or DELETE."
                    );
        };
    }

    private String buildInsertSql(ShadowBaseMessage message) {
        if (message.getColumns() != null && !message.getColumns().isEmpty()) {
            return "INSERT INTO "
                    + message.getTable()
                    + " (" + String.join(", ", message.getColumns()) + ")"
                    + " VALUES ("
                    + message.getData()
                    + ");";
        }
        return "INSERT INTO "
                + message.getTable()
                + " VALUES ("
                + message.getData()
                + ");";
    }

    private String buildUpdateSql(ShadowBaseMessage message) {
        return "UPDATE "
                + message.getTable()
                + " SET "
                + message.getData()
                + " WHERE id = "
                + message.getId()
                + ";";
    }

    private String buildDeleteSql(ShadowBaseMessage message) {
        return "DELETE FROM "
                + message.getTable()
                + " WHERE id = "
                + message.getId()
                + ";";
    }

    /**
     * Resolves the target JDBC connection for a given {@code sandboxId} by querying
     * {@code GET /api/sandboxes/{id}/containers} on the backend, falling back to
     * configured environment defaults when {@code sandboxId} is absent or unreachable.
     */
    DbTarget resolveTarget(String sandboxId) {
        String effectiveSandboxId = sandboxId;
        if ((effectiveSandboxId == null || effectiveSandboxId.isBlank()) && sandboxDiscoveryService != null) {
            effectiveSandboxId = sandboxDiscoveryService.discoverActiveSandboxId().orElse(null);
        }
        if (effectiveSandboxId == null || effectiveSandboxId.isBlank()) {
            return new DbTarget(databaseUrl, databaseUser, databasePassword);
        }
        DbTarget cached = sandboxTargetCache.get(effectiveSandboxId);
        if (cached != null) {
            return cached;
        }
        DbTarget resolved = fetchSandboxTarget(effectiveSandboxId);
        if (resolved != null) {
            sandboxTargetCache.put(effectiveSandboxId, resolved);
            return resolved;
        }
        return new DbTarget(databaseUrl, databaseUser, databasePassword);
    }

    private DbTarget fetchSandboxTarget(String sandboxId) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(backendUrl + "/api/sandboxes/" + sandboxId + "/containers"))
                    .GET()
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return null;
            }

            JsonNode containers = objectMapper.readTree(response.body());
            if (!containers.isArray()) {
                return null;
            }

            for (JsonNode container : containers) {
                String jdbcUrl = container.path("jdbcUrl").asText("");
                String status = container.path("status").asText("");
                if (!jdbcUrl.isBlank() && ("RUNNING".equalsIgnoreCase(status) || status.isBlank())) {
                    String user = container.path("username").asText("");
                    return new DbTarget(
                            jdbcUrl,
                            user.isBlank() ? databaseUser : user,
                            databasePassword
                    );
                }
            }
        } catch (Exception e) {
            System.out.println("[Replay] Could not resolve sandbox " + sandboxId
                    + " from backend, using default DB: " + e.getMessage());
        }
        return null;
    }

    /**
     * Reads an environment variable, returning {@code defaultValue} when unset or blank.
     *
     * @param variableName the environment variable name
     * @param defaultValue the fallback value
     * @return the resolved value
     */
    private static String getEnvironmentVariable(
            String variableName,
            String defaultValue
    ) {

        String value = System.getenv(variableName);

        if (value == null || value.isBlank()) {
            return defaultValue;
        }

        return value;
    }

    /** Prints the current replay metrics to stdout. */
    public void printMetrics() {
        metrics.printMetrics();
    }

    /**
     * Returns the internal metrics tracker for this service instance.
     *
     * @return the {@link ReplayMetrics} object
     */
    public ReplayMetrics getMetrics() {
        return metrics;
    }
}
