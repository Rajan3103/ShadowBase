package com.shadowbase.kafka;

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
    public static final String TOPIC = "shadowbase-topic";

    /**
     * Default consumer group identifier for scaling consumer replicas.
     */
    public static final String GROUP_ID = "shadowbase-consumer-group";

    private static String resolveEnv(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }
}
