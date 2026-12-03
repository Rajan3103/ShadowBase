package com.shadowbase.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Automatically discovers the active/latest Sandbox ID created from the ShadowBase frontend
 * by querying the Spring Boot backend ({@code /api/users} → {@code /api/sandboxes/user/{userId}}).
 * <p>
 * Results are cached briefly (default 5 seconds) so newly created or started sandboxes
 * are picked up automatically without restarting the Kafka replayer.
 */
public class SandboxDiscoveryService {

    private static final long DEFAULT_CACHE_TTL_MS = 5000L;

    private final String backendUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String configuredUserId;
    private final long cacheTtlMs;

    private volatile String cachedSandboxId;
    private volatile long cacheTimestampMs;

    public SandboxDiscoveryService() {
        this(
                resolveEnv("BACKEND_URL", "http://localhost:8080"),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build(),
                resolveEnv("SHADOWBASE_USER_ID", null),
                DEFAULT_CACHE_TTL_MS
        );
    }

    SandboxDiscoveryService(
            String backendUrl,
            HttpClient httpClient,
            String configuredUserId,
            long cacheTtlMs) {
        this.backendUrl = backendUrl;
        this.httpClient = httpClient;
        this.objectMapper = new ObjectMapper();
        this.configuredUserId = configuredUserId;
        this.cacheTtlMs = cacheTtlMs;
    }

    /**
     * Discovers the latest active sandbox ID from the backend.
     *
     * @return the discovered sandbox UUID string, or {@link Optional#empty()} if none found or backend unreachable
     */
    public Optional<String> discoverActiveSandboxId() {
        long now = System.currentTimeMillis();
        if (cachedSandboxId != null && (now - cacheTimestampMs) < cacheTtlMs) {
            return Optional.of(cachedSandboxId);
        }

        Optional<String> discovered = fetchLatestActiveSandboxId();
        if (discovered.isPresent()) {
            cachedSandboxId = discovered.get();
            cacheTimestampMs = now;
        }
        return discovered;
    }

    private Optional<String> fetchLatestActiveSandboxId() {
        List<String> userIds = resolveUserIds();
        if (userIds.isEmpty()) {
            return Optional.empty();
        }

        List<JsonNode> candidates = new ArrayList<>();
        for (String userId : userIds) {
            JsonNode sandboxes = getJson(backendUrl + "/api/sandboxes/user/" + userId);
            if (sandboxes != null && sandboxes.isArray()) {
                for (JsonNode sandbox : sandboxes) {
                    if (isCandidate(sandbox)) {
                        candidates.add(sandbox);
                    }
                }
            }
        }

        return candidates.stream()
                .max(Comparator
                        .comparingInt(SandboxDiscoveryService::priorityScore)
                        .thenComparing(s -> s.path("updatedAt").asText(""))
                        .thenComparing(s -> s.path("createdAt").asText("")))
                .map(s -> s.path("id").asText(null))
                .filter(id -> id != null && !id.isBlank());
    }

    private List<String> resolveUserIds() {
        if (configuredUserId != null && !configuredUserId.isBlank()) {
            return List.of(configuredUserId.trim());
        }

        List<String> ids = new ArrayList<>();
        JsonNode users = getJson(backendUrl + "/api/users");
        if (users != null && users.isArray()) {
            for (JsonNode user : users) {
                String id = user.path("id").asText("");
                if (!id.isBlank()) {
                    ids.add(id);
                }
            }
        }

        if (ids.isEmpty()) {
            JsonNode demo = getJson(backendUrl + "/api/users/demo");
            if (demo != null && demo.isObject()) {
                String id = demo.path("id").asText("");
                if (!id.isBlank()) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private static boolean isCandidate(JsonNode sandbox) {
        String id = sandbox.path("id").asText("");
        if (id.isBlank()) {
            return false;
        }
        String status = sandbox.path("status").asText("");
        return !"STOPPED".equalsIgnoreCase(status) && !"DELETED".equalsIgnoreCase(status);
    }

    private static int priorityScore(JsonNode sandbox) {
        JsonNode containers = sandbox.path("containers");
        if (containers.isArray()) {
            for (JsonNode c : containers) {
                if ("RUNNING".equalsIgnoreCase(c.path("status").asText(""))) {
                    return 2;
                }
            }
        }
        String status = sandbox.path("status").asText("");
        if ("READY".equalsIgnoreCase(status) || "RUNNING".equalsIgnoreCase(status)) {
            return 1;
        }
        return 0;
    }

    private JsonNode getJson(String url) {
        try {
            // BackendAuth adds the service key header, so the secured backend accepts the call.
            HttpRequest request = BackendAuth.newRequest()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return objectMapper.readTree(response.body());
            }
        } catch (Exception ignored) {
            // Backend unreachable or invalid JSON; caller handles null cleanly.
        }
        return null;
    }

    private static String resolveEnv(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }
}
