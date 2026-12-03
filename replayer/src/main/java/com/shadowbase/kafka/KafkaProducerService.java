package com.shadowbase.kafka;

import java.util.Properties;
import java.util.concurrent.Future;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shadowbase.model.ShadowBaseMessage;
import com.shadowbase.service.SandboxDiscoveryService;

/**
 * Service responsible for publishing database change events to Apache Kafka.
 * <p>
 * Serializes {@link ShadowBaseMessage} objects to JSON and dispatches them
 * asynchronously with completion callbacks. Automatically resolves the active
 * {@code sandboxId} from the backend when omitted.
 */
public class KafkaProducerService {

    private final Producer<String, String> producer;
    private final ObjectMapper objectMapper;
    private final String topic;
    private final SandboxDiscoveryService sandboxDiscoveryService;

    /**
     * Initializes Kafka producer client properties and ObjectMapper.
     */
    public KafkaProducerService() {
        Properties properties = new Properties();
        properties.put("bootstrap.servers", KafkaConfig.BOOTSTRAP_SERVERS);
        properties.put("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        properties.put("value.serializer", "org.apache.kafka.common.serialization.StringSerializer");

        this.producer = new KafkaProducer<>(properties);
        this.objectMapper = new ObjectMapper();
        this.topic = KafkaConfig.TOPIC;
        this.sandboxDiscoveryService = new SandboxDiscoveryService();
    }

    /**
     * Constructor used in tests to inject a mock Kafka producer.
     */
    KafkaProducerService(Producer<String, String> producer, String topic) {
        this(producer, topic, null);
    }

    /**
     * Constructor used in tests to inject both a mock Kafka producer and sandbox discovery.
     */
    KafkaProducerService(
            Producer<String, String> producer,
            String topic,
            SandboxDiscoveryService sandboxDiscoveryService) {
        this.producer = producer;
        this.objectMapper = new ObjectMapper();
        this.topic = topic;
        this.sandboxDiscoveryService = sandboxDiscoveryService;
    }

    /**
     * Serializes and publishes a {@link ShadowBaseMessage} to the configured Kafka topic.
     * If {@code message.getSandboxId()} is blank, resolves the active sandbox ID automatically
     * via {@link SandboxDiscoveryService}.
     *
     * @param message the structured database event to send
     * @return a {@link Future} for the send metadata, or {@code null} if {@code message} is null or serialization fails
     */
    public Future<RecordMetadata> sendMessage(ShadowBaseMessage message) {
        if (message == null) {
            return null;
        }
        if ((message.getSandboxId() == null || message.getSandboxId().isBlank())
                && sandboxDiscoveryService != null) {
            sandboxDiscoveryService.discoverActiveSandboxId().ifPresent(message::setSandboxId);
        }
        try {
            String jsonMessage = objectMapper.writeValueAsString(message);
            ProducerRecord<String, String> record = new ProducerRecord<>(
                    topic,
                    String.valueOf(message.getId()),
                    jsonMessage
            );

            return producer.send(record, (metadata, exception) -> {

                if (exception == null && metadata != null) {

                    System.out.println("\n----- Kafka Message Sent -----");

                    System.out.println("Sandbox ID : " + message.getSandboxId());
                    System.out.println("Message ID : " + message.getId());
                    System.out.println("Operation  : " + message.getOperation());
                    System.out.println("Topic      : " + metadata.topic());
                    System.out.println("Partition  : " + metadata.partition());
                    System.out.println("Offset     : " + metadata.offset());

                } else if (exception != null) {

                    System.out.println("Failed to send message");
                    exception.printStackTrace();
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Flushes buffered records and closes the Kafka producer client.
     */
    public void close() {
        producer.flush();
        producer.close();
    }
}
