# Multi-stage Dockerfile for ShadowBase Backend (Java 25)

# Stage 1: Build stage with Maven and Java 25
FROM maven:3-eclipse-temurin-25 AS builder
WORKDIR /app

# Cache Maven dependencies by copying pom.xml first
COPY pom.xml .
RUN mvn dependency:go-offline -B || true

# Copy source code and build executable jar
COPY src ./src
RUN mvn clean package -DskipTests -B

# Stage 2: Slim JRE 25 runtime
FROM eclipse-temurin:25-jre AS runner
WORKDIR /app

# Run as non-root user for security
RUN groupadd -r shadowbase && useradd -r -g shadowbase shadowbase

# Copy compiled jar from builder stage
COPY --from=builder /app/target/*.jar app.jar

RUN chown -R shadowbase:shadowbase /app
USER shadowbase

# Expose backend REST API port
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
