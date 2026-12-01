package com.shadowbase.main;

import com.shadowbase.kafka.KafkaProducerService;
import com.shadowbase.model.ShadowBaseMessage;

import java.util.List;

/**
 * Entry point for publishing test CDC events to the ShadowBase Kafka topic.
 * <p>
 * Sends a sequence of INSERT, UPDATE, and DELETE messages that simulate
 * real database change events captured from a production environment.
 * The replayer consumer will pick these up and replay them against the
 * sandbox database.
 *
 * @author Rohan
 */
public class ProducerMain {

    public static void main(String[] args) {

        KafkaProducerService producer = new KafkaProducerService();

        String sandboxId = "073a3b7a";

        // Build a realistic sequence of CDC events to replay
        List<ShadowBaseMessage> messages = List.of(

                new ShadowBaseMessage(
                        101,
                        "INSERT",
                        "student",
                        "101, 'Rohan', 20",
                        sandboxId
                ),

                new ShadowBaseMessage(
                        102,
                        "INSERT",
                        "student",
                        "102, 'Rajan', 21",
                        sandboxId
                ),

                new ShadowBaseMessage(
                        101,
                        "UPDATE",
                        "student",
                        "name = 'Rohan Naik', age = 21",
                        sandboxId
                ),

                new ShadowBaseMessage(
                        102,
                        "DELETE",
                        "student",
                        null,
                        sandboxId
                )
        );

        System.out.println("===== ShadowBase Replayer Producer =====");
        System.out.println("Sandbox ID : " + sandboxId);
        System.out.println("Events to publish : " + messages.size());
        System.out.println("========================================");

        for (ShadowBaseMessage message : messages) {
            producer.sendMessage(message);
        }

        // Allow async callbacks to complete before closing
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        producer.close();

        System.out.println("\nAll messages published. Producer closed.");
    }
}
