package com.shadowbase.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves a {@code sandboxId} from a Kafka event to a live PostgreSQL JDBC {@link Connection}.
 * <p>
 * Queries {@code GET /api/sandboxes/{sandboxId}/containers} on the Spring Boot backend,
 * caches running container connection targets, and falls back to {@link SandboxDiscoveryService}
 * or environment defaults when {@code sandboxId} is absent or the backend is unreachable.
 */
public class SandboxConnectionService {

    public record DbTarget(String jdbcUrl, String username, String password) {}

    private final String backendUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String defaultDatabaseUrl;
    private final String defaultDatabaseUser;
    private final String defaultDatabasePassword;
    private final SandboxDiscoveryService sandboxDiscoveryService;
    private final Map<String, DbTarget> sandboxTargetCache = new ConcurrentHashMap<>();

    public SandboxConnectionService() {
        this(
                resolveEnv("BACKEND_URL", "http://localhost:8080"),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build(),
                resolveEnv("SHADOWBASE_DB_URL", "jdbc:postgresql://localhost:5432/shadowbase"),
                resolveEnv("SHADOWBASE_DB_USER", "postgres"),
                resolveEnv("SHADOWBASE_DB_PASSWORD", "postgres"),
                new SandboxDiscoveryService()
        );
    }

    SandboxConnectionService(
            String backendUrl,
            HttpClient httpClient,
            String defaultDatabaseUrl,
            String defaultDatabaseUser,
            String defaultDatabasePassword,
            SandboxDiscoveryService sandboxDiscoveryService) {
        this.backendUrl = backendUrl;
        this.httpClient = httpClient;
        this.objectMapper = new ObjectMapper();
        this.defaultDatabaseUrl = defaultDatabaseUrl;
        this.defaultDatabaseUser = defaultDatabaseUser;
        this.defaultDatabasePassword = defaultDatabasePassword;
        this.sandboxDiscoveryService = sandboxDiscoveryService;
    }

    /**
     * Opens a JDBC {@link Connection} for the specified {@code sandboxId}.
     *
     * @param sandboxId target sandbox identifier (may be {@code null} for auto-discovery/default)
     * @return an open JDBC connection
     * @throws SQLException if the sandbox is missing, stopped, or cannot be reached
     */
    public Connection getConnection(String sandboxId) throws SQLException {
        DbTarget target = resolveTarget(sandboxId);
        return DriverManager.getConnection(target.jdbcUrl(), target.username(), target.password());
    }

    /**
     * Resolves the JDBC target for {@code sandboxId}, throwing {@link SQLException}
     * if the backend explicitly reports the sandbox as missing (404) or stopped.
     */
    DbTarget resolveTarget(String sandboxId) throws SQLException {
        String effectiveSandboxId = sandboxId;
        if ((effectiveSandboxId == null || effectiveSandboxId.isBlank()) && sandboxDiscoveryService != null) {
            effectiveSandboxId = sandboxDiscoveryService.discoverActiveSandboxId().orElse(null);
        }
        if (effectiveSandboxId == null || effectiveSandboxId.isBlank()) {
            return new DbTarget(defaultDatabaseUrl, defaultDatabaseUser, defaultDatabasePassword);
        }

        DbTarget cached = sandboxTargetCache.get(effectiveSandboxId);
        if (cached != null) {
            return cached;
        }

        DbTarget resolved = fetchSandboxTarget(effectiveSandboxId);
        if (resolved != null) {
            sandboxTargetCache.put(effectiveSandboxId, resolved);
            return resolved;
        }
        return new DbTarget(defaultDatabaseUrl, defaultDatabaseUser, defaultDatabasePassword);
    }

    /**
     * Clears any cached connection target for {@code sandboxId} (e.g., on SANDBOX_STOPPED / SANDBOX_DELETED).
     */
    public void invalidate(String sandboxId) {
        if (sandboxId != null && !sandboxId.isBlank()) {
            sandboxTargetCache.remove(sandboxId);
        }
    }

    private DbTarget fetchSandboxTarget(String sandboxId) throws SQLException {
        try {
            // BackendAuth adds the service key header, so the secured backend accepts the call.
            HttpRequest request = BackendAuth.newRequest()
                    .uri(URI.create(backendUrl + "/api/sandboxes/" + sandboxId + "/containers"))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 404) {
                throw new SQLException("Sandbox not found: " + sandboxId, "SB404");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return null;
            }

            JsonNode containers = objectMapper.readTree(response.body());
            if (!containers.isArray()) {
                return null;
            }

            boolean sawContainer = false;
            for (JsonNode container : containers) {
                sawContainer = true;
                String jdbcUrl = container.path("jdbcUrl").asText("");
                String status = container.path("status").asText("");
                if (!jdbcUrl.isBlank() && ("RUNNING".equalsIgnoreCase(status) || status.isBlank())) {
                    String user = container.path("username").asText("");
                    return new DbTarget(
                            jdbcUrl,
                            user.isBlank() ? defaultDatabaseUser : user,
                            defaultDatabasePassword
                    );
                }
            }

            if (sawContainer) {
                throw new SQLException("Sandbox database unavailable: " + sandboxId, "08001");
            }
        } catch (SQLException e) {
            throw e;
        } catch (Exception e) {
            System.out.println("[SandboxConnection] Could not resolve sandbox " + sandboxId
                    + " from backend, using default DB: " + e.getMessage());
        }
        return null;
    }

    private static String resolveEnv(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }
}
