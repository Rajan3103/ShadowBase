package com.shadowbase.kafka;

import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;

import com.shadowbase.model.ShadowBaseMessage;
import com.shadowbase.service.CdcEventParser;
import com.shadowbase.service.MessageProcessingService;

/**
 * Service responsible for continuously consuming and deserializing Kafka messages.
 * <p>
 * Subscribes to the configured topic and delegates each {@link ShadowBaseMessage}
 * to the {@link MessageProcessingService} for replay and processing.
 * <p>
 * Registers a JVM shutdown hook for graceful termination so that the consumer
 * stops polling cleanly when the process receives SIGTERM or SIGINT.
 *
 * @author Rohan
 */
public class KafkaConsumerService {

    private final Consumer<String, String> consumer;
    private final CdcEventParser eventParser;
    private final MessageProcessingService processingService;

    /** Flag used by the shutdown hook to break the polling loop. */
    private final AtomicBoolean running = new AtomicBoolean(true);

    /** Tracks the total number of messages processed in this consumer session. */
    private final AtomicLong processedCount = new AtomicLong(0);

    /**
     * Initializes the consumer client configurations and message processing service.
     * Also registers a JVM shutdown hook for graceful stop.
     */
    public KafkaConsumerService() {
        Properties properties = new Properties();
        properties.put("bootstrap.servers", KafkaConfig.BOOTSTRAP_SERVERS);
        properties.put("group.id", KafkaConfig.GROUP_ID);
        properties.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        properties.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        properties.put("auto.offset.reset", "earliest");

        this.consumer = new KafkaConsumer<>(properties);
        this.eventParser = new CdcEventParser();
        this.processingService = new MessageProcessingService();

        // Graceful shutdown: stop polling loop on JVM exit
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[Shutdown] Stopping Kafka consumer...");
            running.set(false);
            consumer.wakeup();
        }, "consumer-shutdown-hook"));
    }

    /**
     * Constructor used in tests to inject a mock Kafka consumer and processing pipeline.
     */
    KafkaConsumerService(
            Consumer<String, String> consumer,
            CdcEventParser eventParser,
            MessageProcessingService processingService) {
        this.consumer = consumer;
        this.eventParser = eventParser;
        this.processingService = processingService;
    }

    /**
     * Subscribes to the topic and starts an infinite polling loop to process incoming messages.
     * The loop exits cleanly when {@link #running} is set to {@code false} by the shutdown hook.
     */
    public void start() {
        List<String> topics = KafkaConfig.getTopics();
        consumer.subscribe(topics);

        System.out.println("===== ShadowBase Kafka Consumer Started =====");
        System.out.println("Topics    : " + topics);
        System.out.println("Group ID  : " + KafkaConfig.GROUP_ID);
        System.out.println("Brokers   : " + KafkaConfig.BOOTSTRAP_SERVERS);
        System.out.println("Polling for messages... (Ctrl+C to stop gracefully)");
        System.out.println("=============================================");

        try {
            while (running.get()) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(1000));
                processRecords(records);
            }
        } catch (org.apache.kafka.common.errors.WakeupException e) {
            // Expected when consumer.wakeup() is called from shutdown hook
            if (running.get()) {
                throw e;
            }
        } finally {
            close();
        }
    }

    /**
     * Processes a batch of polled Kafka records.
     *
     * @param records polled records batch
     */
    void processRecords(ConsumerRecords<String, String> records) {
        if (!records.isEmpty()) {
            System.out.println("\n[Poll] Received " + records.count() + " record(s)");
        }

        for (ConsumerRecord<String, String> record : records) {
            try {
                ShadowBaseMessage message = eventParser.parse(record.value()).orElse(null);
                if (message == null) {
                    continue;
                }
                processingService.process(message);
                processedCount.incrementAndGet();
            } catch (Exception e) {
                System.out.println("[ERROR] Failed to process Kafka record at offset "
                        + record.offset() + " : " + e.getMessage());
                e.printStackTrace();
            }
        }
    }

    /**
     * Closes the Kafka consumer connection cleanly and prints a session summary.
     */
    public void close() {
        consumer.close();
        System.out.println("\n[Consumer] Stopped cleanly.");
        System.out.println("[Consumer] Total messages processed this session: " + processedCount.get());
    }

    /**
     * Returns the total number of messages processed in this consumer session.
     *
     * @return processed message count
     */
    public long getProcessedCount() {
        return processedCount.get();
    }
}
