package com.shadowbase.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shadowbase.model.ShadowBaseMessage;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

/**
 * Parses Kafka message payloads into {@link ShadowBaseMessage} instances.
 * <p>
 * Supports both:
 * <ol>
 *   <li>Direct {@link ShadowBaseMessage} JSON payloads (produced by {@code ProducerMain}).</li>
 *   <li>Debezium CDC envelopes (wrapped under {@code "payload"} or unwrapped), mapping
 *       Debezium operations ({@code c}/{@code r} → {@code INSERT}, {@code u} → {@code UPDATE},
 *       {@code d} → {@code DELETE}) into replayable SQL data payloads.</li>
 * </ol>
 */
public class CdcEventParser {

    private final ObjectMapper objectMapper;
    private final String defaultSandboxId;

    public CdcEventParser() {
        this(new ObjectMapper(), resolveEnv("SHADOWBASE_SANDBOX_ID", null));
    }

    public CdcEventParser(ObjectMapper objectMapper) {
        this(objectMapper, resolveEnv("SHADOWBASE_SANDBOX_ID", null));
    }

    CdcEventParser(ObjectMapper objectMapper, String defaultSandboxId) {
        this.objectMapper = objectMapper;
        this.defaultSandboxId = defaultSandboxId;
    }

    /**
     * Parses a raw Kafka value string into a {@link ShadowBaseMessage}, returning
     * {@link Optional#empty()} for tombstones, null/blank payloads, or non-DML events.
     *
     * @param rawJson raw JSON string from Kafka
     * @return parsed message if replayable, or empty
     * @throws IllegalArgumentException if the payload is malformed JSON
     */
    public Optional<ShadowBaseMessage> parse(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return Optional.empty();
        }

        final JsonNode root;
        try {
            root = objectMapper.readTree(rawJson);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON payload: " + e.getMessage(), e);
        }

        if (root == null || root.isNull()) {
            return Optional.empty();
        }

        if (root.has("operation") && root.has("table")) {
            ShadowBaseMessage direct = objectMapper.convertValue(root, ShadowBaseMessage.class);
            if ((direct.getSandboxId() == null || direct.getSandboxId().isBlank())
                    && defaultSandboxId != null && !defaultSandboxId.isBlank()) {
                direct.setSandboxId(defaultSandboxId);
            }
            return Optional.of(direct);
        }

        JsonNode event = root.has("payload") && root.get("payload").isObject()
                ? root.get("payload")
                : root;

        if (!event.has("op")) {
            return Optional.empty();
        }

        String opCode = event.path("op").asText("");
        String operation = mapDebeziumOp(opCode);
        if (operation == null) {
            return Optional.empty();
        }

        String table = event.path("source").path("table").asText(null);
        if (table == null || table.isBlank()) {
            return Optional.empty();
        }

        JsonNode rowNode = "DELETE".equals(operation)
                ? event.path("before")
                : event.path("after");

        if (rowNode.isMissingNode() || rowNode.isNull() || !rowNode.isObject()) {
            return Optional.empty();
        }

        int id = rowNode.path("id").asInt(0);
        String data = buildSqlData(operation, rowNode);

        ShadowBaseMessage message = new ShadowBaseMessage(id, operation, table, data, defaultSandboxId);
        if ("INSERT".equals(operation)) {
            List<String> columns = new ArrayList<>();
            rowNode.fieldNames().forEachRemaining(columns::add);
            if (!columns.isEmpty()) {
                message.setColumns(columns);
            }
        }
        return Optional.of(message);
    }

    private static String resolveEnv(String name, String fallback) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : fallback;
    }

    private static String mapDebeziumOp(String opCode) {
        return switch (opCode) {
            case "c", "r" -> "INSERT";
            case "u" -> "UPDATE";
            case "d" -> "DELETE";
            default -> null;
        };
    }

    private static String buildSqlData(String operation, JsonNode rowNode) {
        if ("DELETE".equals(operation)) {
            return "";
        }

        StringJoiner joiner = new StringJoiner(", ");
        Iterator<Map.Entry<String, JsonNode>> fields = rowNode.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String col = entry.getKey();
            String literal = toSqlLiteral(entry.getValue());
            if ("INSERT".equals(operation)) {
                joiner.add(literal);
            } else if ("UPDATE".equals(operation) && !"id".equalsIgnoreCase(col)) {
                joiner.add(col + " = " + literal);
            }
        }
        return joiner.toString();
    }

    private static String toSqlLiteral(JsonNode value) {
        if (value == null || value.isNull()) {
            return "NULL";
        }
        if (value.isNumber() || value.isBoolean()) {
            return value.asText();
        }
        String text = value.asText().replace("'", "''");
        return "'" + text + "'";
    }
}
