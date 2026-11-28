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

    /** Wall-clock time at which the replay result was created. */
    private final LocalDateTime timestamp;

    private ReplayResult(boolean success, String sql, String errorMessage) {
        this.success = success;
        this.sql = sql;
        this.errorMessage = errorMessage;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * Creates a successful replay result.
     *
     * @param sql the SQL that was executed successfully
     * @return a {@link ReplayResult} with {@code success = true}
     */
    public static ReplayResult success(String sql) {
        return new ReplayResult(true, sql, null);
    }

    /**
     * Creates a failed replay result.
     *
     * @param sql          the SQL that failed (may be {@code null} if build failed)
     * @param errorMessage the error message from the exception
     * @return a {@link ReplayResult} with {@code success = false}
     */
    public static ReplayResult failure(String sql, String errorMessage) {
        return new ReplayResult(false, sql, errorMessage);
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
