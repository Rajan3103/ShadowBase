# ---- Build stage ----
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

# Cache dependencies first
COPY pom.xml .
RUN mvn -B dependency:go-offline -q

# Build the project (skip integration tests that need a live DB)
COPY src ./src
RUN mvn -B package -DskipTests -q

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /app/target/replayer-1.0-SNAPSHOT.jar replayer.jar

# ── Environment variables ──────────────────────────────────────────────────────
# Override these at runtime with -e / docker-compose environment block.

# Backend Spring Boot base URL
ENV BACKEND_URL=http://localhost:8080

# Kafka bootstrap servers (comma-separated host:port pairs)
ENV KAFKA_BOOTSTRAP_SERVERS=localhost:9092
ENV KAFKA_TOPIC=shadowbase-topic
ENV KAFKA_TOPICS=shadowbase-events,shadowbase-topic,shadowbase_mysql.shadowbase_cdc.customers
ENV KAFKA_GROUP_ID=shadowbase-consumer-group

# Optional active sandbox ID for routing Debezium CDC events
ENV SHADOWBASE_SANDBOX_ID=

# PostgreSQL connection (used by SqlReplayService)
ENV SHADOWBASE_DB_URL=jdbc:postgresql://localhost:5432/shadowbase
ENV SHADOWBASE_DB_USER=postgres
ENV SHADOWBASE_DB_PASSWORD=postgres

# ──────────────────────────────────────────────────────────────────────────────

ENTRYPOINT ["java", "-jar", "replayer.jar"]
