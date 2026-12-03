package com.shadowbase.backend.websocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.dto.MetricsSummaryResponse;
import com.shadowbase.backend.dto.ReplayErrorDto;
import com.shadowbase.backend.security.JwtService;
import com.shadowbase.backend.security.SecurityConfig;
import com.shadowbase.backend.service.MetricsService;

import javax.crypto.SecretKey;
import java.util.UUID;

/**
 * The live-metrics WebSocket: what a dashboard receives, and who may connect.
 */
class MetricsWebSocketHandlerTest {

    private MetricsService metricsService;
    private MetricsWebSocketHandler handler;
    private List<String> received; // the JSON messages the fake dashboard got

    @BeforeEach
    void setUp() throws Exception {
        metricsService = mock(MetricsService.class);
        handler = new MetricsWebSocketHandler(metricsService); // no background thread in tests
        received = new ArrayList<>();
        when(metricsService.getMetrics()).thenReturn(metrics(10, 1));
        when(metricsService.getRecentErrors(anyInt())).thenReturn(List.of(error("e1", 100)));
    }

    private static MetricsSummaryResponse metrics(long replayed, long failed) {
        return MetricsSummaryResponse.builder().replayed(replayed).failed(failed).errorRate(10.0).lastUpdatedTs(System.currentTimeMillis()).build();
    }

    private static ReplayErrorDto error(String id, long ts) {
        return ReplayErrorDto.builder().id(id).ts(ts).table("customers").operation("INSERT").sqlState("42703").message("boom " + id).build();
    }

    /** A fake browser connection that records what it is sent. */
    private WebSocketSession fakeDashboard(String id) throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        org.mockito.Mockito.doAnswer(call -> {
            WebSocketMessage<?> message = call.getArgument(0);
            received.add(((TextMessage) message).getPayload());
            return null;
        }).when(session).sendMessage(any());
        return session;
    }

    @Test
    void newDashboardGetsCurrentMetricsAndRecentErrors() throws Exception {
        handler.afterConnectionEstablished(fakeDashboard("s1"));

        assertEquals(2, received.size());
        assertTrue(received.get(0).contains("\"type\":\"metrics\"") && received.get(0).contains("\"replayed\":10"));
        assertTrue(received.get(1).contains("\"type\":\"error\"") && received.get(1).contains("boom e1"));
        assertEquals(1, handler.connectedCount());
    }

    @Test
    void onlyChangesArePushed() throws Exception {
        handler.afterConnectionEstablished(fakeDashboard("s1"));
        handler.pushChanges();      // first check: counts not pushed by the loop yet → metrics once
        received.clear();

        handler.pushChanges();      // nothing changed → nothing sent
        assertTrue(received.isEmpty());

        when(metricsService.getMetrics()).thenReturn(metrics(11, 2));
        when(metricsService.getRecentErrors(anyInt())).thenReturn(List.of(error("e2", 200), error("e1", 100)));
        handler.pushChanges();      // new counts + one new error (e1 was already sent)

        assertEquals(2, received.size());
        assertTrue(received.get(0).contains("\"replayed\":11"));
        assertTrue(received.get(1).contains("boom e2"));
    }

    @Test
    void closedDashboardIsForgotten() throws Exception {
        WebSocketSession session = fakeDashboard("s1");
        handler.afterConnectionEstablished(session);
        handler.afterConnectionClosed(session, org.springframework.web.socket.CloseStatus.NORMAL);
        assertEquals(0, handler.connectedCount());
    }

    @Test
    void handshakeNeedsAValidToken() throws Exception {
        SecurityConfig config = new SecurityConfig();
        SecretKey key = config.jwtSecretKey(SecurityConfig.DEV_JWT_SECRET);
        JwtHandshakeInterceptor interceptor = new JwtHandshakeInterceptor(config.jwtDecoder(key));
        String token = new JwtService(config.jwtEncoder(key), 8)
                .issueToken(User.builder().id(UUID.randomUUID()).emailId("client@shadowbase.dev").role(UserRole.CLIENT).build())
                .token();

        assertTrue(handshake(interceptor, "token=" + token, HttpStatus.OK));
        assertFalse(handshake(interceptor, "", HttpStatus.UNAUTHORIZED));
        assertFalse(handshake(interceptor, "token=not.a.token", HttpStatus.UNAUTHORIZED));
    }

    private static boolean handshake(JwtHandshakeInterceptor interceptor, String query, HttpStatus expectedWhenRefused)
            throws java.io.IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/metrics");
        request.setQueryString(query);
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        ServerHttpResponse response = new ServletServerHttpResponse(servletResponse);
        boolean allowed = interceptor.beforeHandshake(new ServletServerHttpRequest(request), response, null, new java.util.HashMap<>());
        response.flush();
        if (!allowed) {
            assertEquals(expectedWhenRefused.value(), servletResponse.getStatus());
        }
        return allowed;
    }
}
