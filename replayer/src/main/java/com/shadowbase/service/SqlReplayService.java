package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;

import java.net.http.HttpClient;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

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
    private final SandboxConnectionService connectionService;

    record DbTarget(String jdbcUrl, String username, String password) {}

    public SqlReplayService() {
        this(new SandboxConnectionService());
    }

    public SqlReplayService(SandboxConnectionService connectionService) {
        this.metrics = new ReplayMetrics();
        this.connectionService = connectionService;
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
        this(new SandboxConnectionService(
                backendUrl,
                httpClient,
                databaseUrl,
                databaseUser,
                databasePassword,
                sandboxDiscoveryService
        ));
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

        try (
                Connection connection = connectionService.getConnection(message.getSandboxId());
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

    DbTarget resolveTarget(String sandboxId) throws SQLException {
        SandboxConnectionService.DbTarget target = connectionService.resolveTarget(sandboxId);
        return new DbTarget(target.jdbcUrl(), target.username(), target.password());
    }

    public SandboxConnectionService getConnectionService() {
        return connectionService;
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
