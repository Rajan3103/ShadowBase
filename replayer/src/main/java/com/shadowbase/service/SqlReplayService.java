package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;

import java.sql.Connection;
import java.sql.DriverManager;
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

    private final String databaseUrl;
    private final String databaseUser;
    private final String databasePassword;

    public SqlReplayService() {

        this.metrics = new ReplayMetrics();

        this.databaseUrl = getEnvironmentVariable(
                "SHADOWBASE_DB_URL",
                "jdbc:postgresql://localhost:5432/shadowbase"
        );

        this.databaseUser = getEnvironmentVariable(
                "SHADOWBASE_DB_USER",
                "postgres"
        );

        this.databasePassword = getEnvironmentVariable(
                "SHADOWBASE_DB_PASSWORD",
                "postgres"
        );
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
                Connection connection = DriverManager.getConnection(
                        databaseUrl,
                        databaseUser,
                        databasePassword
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
                    exception.getMessage()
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
     * Reads an environment variable, returning {@code defaultValue} when unset or blank.
     *
     * @param variableName the environment variable name
     * @param defaultValue the fallback value
     * @return the resolved value
     */
    private String getEnvironmentVariable(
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
