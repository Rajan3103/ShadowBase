package com.shadowbase.backend.websocket;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.shadowbase.backend.dto.MetricsSummaryResponse;
import com.shadowbase.backend.dto.ReplayErrorDto;
import com.shadowbase.backend.service.MetricsService;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pushes live metrics and replay errors to every connected dashboard over a WebSocket
 * ({@code ws://.../ws/metrics?token=...}), instead of each dashboard asking every 2 seconds.
 * <p>
 * Messages are JSON text:
 * <pre>
 * { "type": "metrics", "data": { "replayed": 120, "failed": 3, "errorRate": 2.5, "lastUpdatedTs": ... } }
 * { "type": "error",   "data": { "id": "...", "ts": ..., "table": "customers", "operation": "INSERT", ... } }
 * </pre>
 * How: once a second a background thread reads MetricsService. If the counts changed it sends
 * "metrics" to everyone; each replay error is sent once, as "error". A dashboard that has just
 * connected gets the current metrics and recent errors straight away.
 * Nothing is sent while nobody is connected.
 */
@Slf4j
public class MetricsWebSocketHandler extends TextWebSocketHandler {

    private static final long CHECK_EVERY_MS = 1000;
    private static final int RECENT_ERRORS = 50;
    private static final int MAX_REMEMBERED_ERROR_IDS = 1000;

    private final MetricsService metricsService;
    private final JsonMapper json = JsonMapper.builder().build();
    // Every connected dashboard. The decorator lets several threads send safely.
    private final Set<WebSocketSession> sessions = new CopyOnWriteArraySet<>();
    // Error ids already pushed (oldest forgotten first), so each error is sent only once.
    private final Set<String> sentErrorIds = new LinkedHashSet<>();
    private ScheduledExecutorService scheduler;
    // The counts last pushed, e.g. "120/3". (MetricsService's lastUpdatedTs is simply "now",
    // so it can't tell us whether anything changed; the counts can.)
    private String lastSentCounts = null;

    public MetricsWebSocketHandler(MetricsService metricsService) {
        this.metricsService = metricsService;
    }

    @PostConstruct
    void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "metrics-websocket");
            thread.setDaemon(true); // never keeps the JVM alive on shutdown
            return thread;
        });
        scheduler.scheduleWithFixedDelay(this::pushChanges, CHECK_EVERY_MS, CHECK_EVERY_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }

    // ---- A dashboard connected: send the current numbers and recent errors straight away ----
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, 5000, 512 * 1024);
        sessions.add(safe);
        send(safe, "metrics", metricsService.getMetrics());
        for (ReplayErrorDto error : oldestFirst(metricsService.getRecentErrors(RECENT_ERRORS))) {
            send(safe, "error", error);
        }
        synchronized (sentErrorIds) {
            for (ReplayErrorDto error : metricsService.getRecentErrors(RECENT_ERRORS)) {
                rememberErrorId(error.getId());
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.removeIf(s -> s.getId().equals(session.getId()));
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        sessions.removeIf(s -> s.getId().equals(session.getId()));
    }

    /** Runs every second: send what changed to every dashboard. Never throws. */
    void pushChanges() {
        if (sessions.isEmpty()) {
            return;
        }
        try {
            MetricsSummaryResponse metrics = metricsService.getMetrics();
            String counts = metrics.getReplayed() + "/" + metrics.getFailed();
            if (!counts.equals(lastSentCounts)) {
                lastSentCounts = counts;
                broadcast("metrics", metrics);
            }
            List<ReplayErrorDto> newErrors = new ArrayList<>();
            synchronized (sentErrorIds) {
                for (ReplayErrorDto error : metricsService.getRecentErrors(RECENT_ERRORS)) {
                    if (error.getId() != null && !sentErrorIds.contains(error.getId())) {
                        newErrors.add(error);
                        rememberErrorId(error.getId());
                    }
                }
            }
            for (ReplayErrorDto error : oldestFirst(newErrors)) {
                broadcast("error", error);
            }
        } catch (RuntimeException e) {
            log.warn("Could not push metrics over WebSocket: {}", e.getMessage());
        }
    }

    private void rememberErrorId(String id) {
        if (id == null) {
            return;
        }
        sentErrorIds.add(id);
        while (sentErrorIds.size() > MAX_REMEMBERED_ERROR_IDS) {
            sentErrorIds.remove(sentErrorIds.iterator().next());
        }
    }

    private static List<ReplayErrorDto> oldestFirst(List<ReplayErrorDto> errors) {
        List<ReplayErrorDto> sorted = new ArrayList<>(errors);
        sorted.sort(Comparator.comparingLong(ReplayErrorDto::getTs));
        return sorted;
    }

    private void broadcast(String type, Object data) {
        for (WebSocketSession session : sessions) {
            send(session, type, data);
        }
    }

    private void send(WebSocketSession session, String type, Object data) {
        if (!session.isOpen()) {
            sessions.remove(session);
            return;
        }
        try {
            session.sendMessage(new TextMessage(json.writeValueAsString(Map.of("type", type, "data", data))));
        } catch (IOException | RuntimeException e) {
            log.debug("Dropping a WebSocket that failed to receive: {}", e.getMessage());
            sessions.remove(session);
        }
    }

    /** How many dashboards are connected (used by tests). */
    int connectedCount() {
        return sessions.size();
    }
}
