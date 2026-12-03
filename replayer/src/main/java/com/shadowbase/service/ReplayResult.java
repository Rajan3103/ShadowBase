package com.shadowbase.service;

import java.time.LocalDateTime;

/**
 * Immutable record of the outcome of a single SQL replay attempt.
 * <p>
 * Use the static factory methods {@link #success(String)} and
 * {@link #failure(String, String)} to construct instances.
 *
 * @author Rohan
 */
public class ReplayResult {

    private final boolean success;
    private final String sql;
    private final String errorMessage;
    private final String sqlState;

    /** Wall-clock time at which the replay result was created. */
    private final LocalDateTime timestamp;

    private ReplayResult(boolean success, String sql, String errorMessage, String sqlState) {
        this.success = success;
        this.sql = sql;
        this.errorMessage = errorMessage;
        this.sqlState = sqlState;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * Creates a successful replay result.
     *
     * @param sql the SQL that was executed successfully
     * @return a {@link ReplayResult} with {@code success = true}
     */
    public static ReplayResult success(String sql) {
        return new ReplayResult(true, sql, null, null);
    }

    /**
     * Creates a failed replay result.
     *
     * @param sql          the SQL that failed (may be {@code null} if build failed)
     * @param errorMessage the error message from the exception
     * @return a {@link ReplayResult} with {@code success = false}
     */
    public static ReplayResult failure(String sql, String errorMessage) {
        return new ReplayResult(false, sql, errorMessage, null);
    }

    /**
     * Creates a failed replay result with a JDBC SQLState code.
     *
     * @param sql          the SQL that failed (may be {@code null} if build failed)
     * @param errorMessage the error message from the exception
     * @param sqlState     the 5-character SQLState code (may be {@code null})
     * @return a {@link ReplayResult} with {@code success = false}
     */
    public static ReplayResult failure(String sql, String errorMessage, String sqlState) {
        return new ReplayResult(false, sql, errorMessage, sqlState);
    }

    /** @return {@code true} if the SQL replay executed without error */
    public boolean isSuccess() {
        return success;
    }

    /** @return the SQL string that was attempted */
    public String getSql() {
        return sql;
    }

    /** @return the error message, or {@code null} on success */
    public String getErrorMessage() {
        return errorMessage;
    }

    /** @return the SQLState code, or {@code null} when unavailable */
    public String getSqlState() {
        return sqlState;
    }

    /** @return the timestamp when this result was created */
    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    @Override
    public String toString() {
        return "ReplayResult{"
                + "success=" + success
                + ", sql='" + sql + '\''
                + ", errorMessage='" + errorMessage + '\''
                + ", timestamp=" + timestamp
                + '}';
    }
}
