package com.shadowbase.kafka;

import java.util.Arrays;
import java.util.List;

/**
 * Central configuration constants for Kafka producers and consumers in ShadowBase replayer.
 * <p>
 * Values are resolved from environment variables first, with safe local-dev defaults.
 */
public class KafkaConfig {

    /**
     * Comma-separated list of Kafka broker host-port pairs.
     * Resolved from {@code KAFKA_BOOTSTRAP_SERVERS} env-var, defaulting to {@code localhost:9092}.
     */
    public static final String BOOTSTRAP_SERVERS =
            resolveEnv("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092");

    /**
     * Default Kafka topic used for broadcasting database CDC and change-events.
     */
    public static final String TOPIC =
            resolveEnv("KAFKA_TOPIC", "shadowbase-topic");

    /**
     * Comma-separated Kafka topics to subscribe to in consumer mode.
     * Includes {@code shadowbase-events}, {@code shadowbase-topic}, and the Debezium MySQL CDC topic.
     */
    public static final String TOPICS =
            resolveEnv("KAFKA_TOPICS", "shadowbase-events,shadowbase-topic,shadowbase_mysql.shadowbase_cdc.customers");

    /**
     * Default consumer group identifier for scaling consumer replicas.
     */
    public static final String GROUP_ID =
            resolveEnv("KAFKA_GROUP_ID", "shadowbase-consumer-group");

    /**
     * Returns the parsed list of Kafka topics to subscribe to.
     *
     * @return non-empty list of topic names
     */
    public static List<String> getTopics() {
        List<String> topics = Arrays.stream(TOPICS.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        return topics.isEmpty() ? List.of(TOPIC) : topics;
    }

    private static String resolveEnv(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }
}
