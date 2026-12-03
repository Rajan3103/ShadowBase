package com.shadowbase.kafka;

import com.shadowbase.model.ShadowBaseMessage;
import com.shadowbase.service.CdcEventParser;
import com.shadowbase.service.MessageProcessingService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link KafkaConsumerService} record processing.
 */
class KafkaConsumerServiceTest {

    @Test
    void shouldProcessValidRecordsAndSkipTombstonesAndMalformedJson() {
        MockConsumer<String, String> mockConsumer = new MockConsumer<>(OffsetResetStrategy.EARLIEST);
        List<ShadowBaseMessage> processed = new ArrayList<>();

        MessageProcessingService stubProcessor = new MessageProcessingService() {
            @Override
            public void process(ShadowBaseMessage message) {
                processed.add(message);
            }
        };

        KafkaConsumerService service = new KafkaConsumerService(
                mockConsumer,
                new CdcEventParser(),
                stubProcessor
        );

        String topic = "shadowbase_mysql.shadowbase_cdc.customers";
        TopicPartition tp = new TopicPartition(topic, 0);

        List<ConsumerRecord<String, String>> recordList = List.of(
                new ConsumerRecord<>(topic, 0, 0L, "1",
                        "{\"id\":1,\"operation\":\"INSERT\",\"table\":\"customers\",\"data\":\"1,'Rohan'\"}"),
                new ConsumerRecord<>(topic, 0, 1L, "1", null),
                new ConsumerRecord<>(topic, 0, 2L, "bad", "{not-json"),
                new ConsumerRecord<>(topic, 0, 3L, "2",
                        "{\"payload\":{\"before\":null,\"after\":{\"id\":2,\"email\":\"a@b.com\"},\"source\":{\"table\":\"customers\"},\"op\":\"c\"}}")
        );

        ConsumerRecords<String, String> batch = new ConsumerRecords<>(Map.of(tp, recordList));
        service.processRecords(batch);

        assertEquals(2, service.getProcessedCount());
        assertEquals(2, processed.size());
        assertEquals(1, processed.get(0).getId());
        assertEquals(2, processed.get(1).getId());
        assertEquals("INSERT", processed.get(1).getOperation());
        assertEquals(List.of("id", "email"), processed.get(1).getColumns());
    }
}
