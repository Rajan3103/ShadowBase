package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reports column-level usage statistics to the ShadowBase backend after every replayed event.
 * <p>
 * POSTs to {@code POST /api/analysis/column-usage} with payloads matching
 * {@code RecordColumnUsageRequest}:
 * <pre>
 *   { "table": "tableName", "column": "col1", "count": 1 }
 * </pre>
 * so that the dashboard and heavy-column warnings are driven by real replay traffic.
 *
 * @author Rohan
 */
public class ColumnUsageReporter {

    private static final String COLUMN_USAGE_PATH = "/api/analysis/column-usage";

    /** Matches bare identifiers: word chars and dots (schema.table allowed) */
    private static final Pattern COLUMN_ASSIGNMENT_PATTERN =
            Pattern.compile("([\\w.]+)\\s*=", Pattern.CASE_INSENSITIVE);

    private final HttpClient httpClient;
    private final String backendUrl;

    /**
     * @param httpClient shared HTTP client
     * @param backendUrl backend base URL, e.g. {@code http://localhost:8080}
     */
    public ColumnUsageReporter(HttpClient httpClient, String backendUrl) {
        this.httpClient = httpClient;
        this.backendUrl = backendUrl;
    }

    /**
     * Extracts the columns touched by {@code message} and POSTs the usage map to the backend.
     * Network failures are logged but never rethrown so that the replay pipeline is unaffected.
     *
     * @param message the CDC event that was just replayed
     */
    public void report(ShadowBaseMessage message) {

        String table = message.getTable();
        if (table == null || table.isBlank()) {
            return;
        }

        Map<String, Integer> columns = extractColumns(message);
        if (columns.isEmpty()) {
            return;
        }

        for (Map.Entry<String, Integer> entry : columns.entrySet()) {
            String json = buildRecordJson(table, entry.getKey(), entry.getValue());
            postToBackend(json);
        }
    }

    // -------------------------------------------------------------------------
    // Column extraction
    // -------------------------------------------------------------------------

    /**
     * Extracts column names from a CDC message based on its operation type.
     * <ul>
     *   <li>INSERT  – counts every positional value as generic column usage (col_1, col_2…)
     *       when no explicit column list is present; otherwise parses {@code col=value} pairs.</li>
     *   <li>UPDATE  – parses {@code SET col=value} assignments.</li>
     *   <li>DELETE  – records the {@code id} column (always used in WHERE clause).</li>
     * </ul>
     */
    private Map<String, Integer> extractColumns(ShadowBaseMessage message) {

        Map<String, Integer> columns = new LinkedHashMap<>();
        String op = message.getOperation();

        if (op == null) {
            return columns;
        }

        switch (op.toUpperCase().trim()) {

            case "INSERT" -> {
                if (message.getColumns() != null && !message.getColumns().isEmpty()) {
                    for (String col : message.getColumns()) {
                        if (col != null && !col.isBlank()) {
                            columns.merge(col.trim(), 1, Integer::sum);
                        }
                    }
                    break;
                }
                // data is comma-separated values; we don't know column names but we know count
                String data = message.getData();
                if (data != null && !data.isBlank()) {
                    // Try to find col=value pairs first (some producers embed them)
                    Matcher m = COLUMN_ASSIGNMENT_PATTERN.matcher(data);
                    boolean foundAssignment = false;
                    while (m.find()) {
                        columns.merge(m.group(1), 1, Integer::sum);
                        foundAssignment = true;
                    }
                    if (!foundAssignment) {
                        // Fall back: count positional values and name them generically
                        String[] parts = data.split(",");
                        for (int i = 0; i < parts.length; i++) {
                            columns.put("col_" + (i + 1), 1);
                        }
                    }
                }
            }

            case "UPDATE" -> {
                // data is "col1 = val1, col2 = val2"
                String data = message.getData();
                if (data != null && !data.isBlank()) {
                    Matcher m = COLUMN_ASSIGNMENT_PATTERN.matcher(data);
                    while (m.find()) {
                        columns.merge(m.group(1), 1, Integer::sum);
                    }
                }
                // The WHERE clause always touches the id column
                columns.merge("id", 1, Integer::sum);
            }

            case "DELETE" ->
                // Only the id column is used in the WHERE clause
                    columns.put("id", 1);
        }

        return columns;
    }

    // -------------------------------------------------------------------------
    // JSON building (no extra library needed)
    // -------------------------------------------------------------------------

    /**
     * Builds a {@code RecordColumnUsageRequest} JSON payload:
     * <pre>{ "table": "customers", "column": "email", "count": 1 }</pre>
     */
    private String buildRecordJson(String table, String column, int count) {
        return "{\"table\":\"" + escapeJson(table)
                + "\",\"column\":\"" + escapeJson(column)
                + "\",\"count\":" + count + "}";
    }

    // -------------------------------------------------------------------------
    // HTTP call
    // -------------------------------------------------------------------------

    private void postToBackend(String json) {

        String url = backendUrl + COLUMN_USAGE_PATH;

        try {
            // BackendAuth adds the service key header, so the secured backend accepts the call.
            HttpRequest request = BackendAuth.newRequest()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            System.out.println("[ColumnUsage] POST " + url
                    + " → " + response.statusCode());

        } catch (Exception e) {
            System.out.println("[ColumnUsage] Could not send usage to backend: "
                    + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String escapeJson(String value) {
        if (value == null) return "";
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
