package com.shadowbase.backend.websocket;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.shadowbase.backend.service.MetricsService;

/**
 * Turns on WebSockets and registers the live-metrics socket at {@code /ws/metrics}.
 * <p>
 * Allowed origins: the browser sends the page's address ("Origin") when it opens a socket.
 * The frontend runs on another port (Vite, :5173), so those addresses must be allowed
 * explicitly ({@code shadowbase.websocket.allowed-origins}).
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final MetricsWebSocketHandler metricsHandler;
    private final JwtDecoder jwtDecoder;
    private final String[] allowedOrigins;

    public WebSocketConfig(MetricsWebSocketHandler metricsHandler, JwtDecoder jwtDecoder,
                           @Value("${shadowbase.websocket.allowed-origins:http://localhost:*,http://127.0.0.1:*}")
                           String[] allowedOrigins) {
        this.metricsHandler = metricsHandler;
        this.jwtDecoder = jwtDecoder;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(metricsHandler, "/ws/metrics")
                .addInterceptors(new JwtHandshakeInterceptor(jwtDecoder))
                .setAllowedOriginPatterns(allowedOrigins);
    }

    /** One shared handler: it keeps the list of connected dashboards. */
    @Configuration
    static class HandlerConfig {
        @Bean
        MetricsWebSocketHandler metricsWebSocketHandler(MetricsService metricsService) {
            return new MetricsWebSocketHandler(metricsService);
        }
    }
}
