package com.shadowbase.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shadowbase.model.ShadowBaseMessage;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link KafkaProducerService} using Kafka's {@link MockProducer}.
 */
class KafkaProducerServiceTest {

    @Test
    void shouldSerializeAndPublishMessageToTopic() throws Exception {
        MockProducer<String, String> mockProducer = new MockProducer<>(
                true, null, new StringSerializer(), new StringSerializer()
        );
        KafkaProducerService service = new KafkaProducerService(mockProducer, "shadowbase-topic");

        ShadowBaseMessage message = new ShadowBaseMessage(
                101, "INSERT", "customers", "101, 'Rohan'", "sb-1");

        service.sendMessage(message);

        assertEquals(1, mockProducer.history().size());
        ProducerRecord<String, String> sent = mockProducer.history().get(0);
        assertEquals("shadowbase-topic", sent.topic());
        assertEquals("101", sent.key());

        ShadowBaseMessage deserialized = new ObjectMapper().readValue(sent.value(), ShadowBaseMessage.class);
        assertEquals(101, deserialized.getId());
        assertEquals("INSERT", deserialized.getOperation());
        assertEquals("customers", deserialized.getTable());
        assertEquals("sb-1", deserialized.getSandboxId());
    }

    @Test
    void shouldIgnoreNullMessage() {
        MockProducer<String, String> mockProducer = new MockProducer<>(
                true, null, new StringSerializer(), new StringSerializer()
        );
        KafkaProducerService service = new KafkaProducerService(mockProducer, "shadowbase-topic");

        assertNull(service.sendMessage(null));
        assertTrue(mockProducer.history().isEmpty());
    }
}
