package com.shadowbase.service;

import com.shadowbase.model.ShadowBaseMessage;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link CdcEventParser}.
 */
class CdcEventParserTest {

    private final CdcEventParser parser = new CdcEventParser();

    @Test
    void shouldParseDirectShadowBaseMessage() {
        String json = """
                {
                  "id": 7,
                  "operation": "INSERT",
                  "table": "customers",
                  "data": "7, 'Rohan'",
                  "sandboxId": "sb-123"
                }
                """;

        Optional<ShadowBaseMessage> result = parser.parse(json);

        assertTrue(result.isPresent());
        ShadowBaseMessage msg = result.get();
        assertEquals(7, msg.getId());
        assertEquals("INSERT", msg.getOperation());
        assertEquals("customers", msg.getTable());
        assertEquals("7, 'Rohan'", msg.getData());
        assertEquals("sb-123", msg.getSandboxId());
    }

    @Test
    void shouldParseDebeziumInsertEnvelope() {
        String json = """
                {
                  "payload": {
                    "before": null,
                    "after": {
                      "id": 42,
                      "name": "O'Reilly",
                      "active": true
                    },
                    "source": {
                      "table": "customers"
                    },
                    "op": "c"
                  }
                }
                """;

        Optional<ShadowBaseMessage> result = parser.parse(json);

        assertTrue(result.isPresent());
        ShadowBaseMessage msg = result.get();
        assertEquals(42, msg.getId());
        assertEquals("INSERT", msg.getOperation());
        assertEquals("customers", msg.getTable());
        assertEquals("42, 'O''Reilly', true", msg.getData());
        assertEquals(java.util.List.of("id", "name", "active"), msg.getColumns());
    }

    @Test
    void shouldParseDebeziumUpdateAndDeleteEnvelopes() {
        String updateJson = """
                {
                  "before": { "id": 10, "name": "Old" },
                  "after": { "id": 10, "name": "New" },
                  "source": { "table": "customers" },
                  "op": "u"
                }
                """;
        String deleteJson = """
                {
                  "before": { "id": 10, "name": "New" },
                  "after": null,
                  "source": { "table": "customers" },
                  "op": "d"
                }
                """;

        ShadowBaseMessage updateMsg = parser.parse(updateJson).orElseThrow();
        assertEquals("UPDATE", updateMsg.getOperation());
        assertEquals(10, updateMsg.getId());
        assertEquals("name = 'New'", updateMsg.getData());

        ShadowBaseMessage deleteMsg = parser.parse(deleteJson).orElseThrow();
        assertEquals("DELETE", deleteMsg.getOperation());
        assertEquals(10, deleteMsg.getId());
        assertEquals("", deleteMsg.getData());
    }

    @Test
    void shouldIgnoreTombstonesAndBlankPayloads() {
        assertTrue(parser.parse(null).isEmpty());
        assertTrue(parser.parse("   ").isEmpty());
        assertTrue(parser.parse("null").isEmpty());
        assertTrue(parser.parse("{\"ddl\":\"CREATE TABLE x (id INT)\"}").isEmpty());
    }

    @Test
    void shouldParseJsonObjectDataPayloadWithEventIdAndEventType() {
        String json = """
                {
                  "eventId": "evt-001",
                  "eventType": "DATA_CHANGE",
                  "sandboxId": "sb-123456",
                  "operation": "INSERT",
                  "table": "student",
                  "data": {
                    "id": 101,
                    "name": "Test",
                    "age": 20
                  }
                }
                """;

        ShadowBaseMessage msg = parser.parse(json).orElseThrow();
        assertEquals("evt-001", msg.getEventId());
        assertEquals("DATA_CHANGE", msg.getEventType());
        assertEquals("sb-123456", msg.getSandboxId());
        assertEquals("INSERT", msg.getOperation());
        assertEquals("student", msg.getTable());
        assertEquals(101, msg.getId());
        assertEquals("101, 'Test', 20", msg.getData());
        assertEquals(java.util.List.of("id", "name", "age"), msg.getColumns());
    }

    @Test
    void shouldParseSandboxLifecycleControlEvent() {
        String json = """
                {
                  "eventId": "evt-100",
                  "eventType": "SANDBOX_CREATED",
                  "sandboxId": "sb-8f32a91c"
                }
                """;

        ShadowBaseMessage msg = parser.parse(json).orElseThrow();
        assertEquals("evt-100", msg.getEventId());
        assertEquals("SANDBOX_CREATED", msg.getEventType());
        assertEquals("sb-8f32a91c", msg.getSandboxId());
        assertNull(msg.getOperation());
    }
}
