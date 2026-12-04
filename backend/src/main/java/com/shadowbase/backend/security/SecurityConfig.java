package com.shadowbase.backend.security;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * Who may call which endpoint.
 * <p>
 * How a request is checked:
 * <ol>
 *   <li>The replayer sends {@code X-ShadowBase-Service-Key} → role SERVICE
 *       ({@link ServiceKeyAuthenticationFilter}).</li>
 *   <li>The frontend sends {@code Authorization: Bearer <token>} from {@code POST /api/auth/login}
 *       → role ADMIN or CLIENT (from the token's "roles" claim).</li>
 *   <li>The rules below decide if that role may call the endpoint: no login → 401,
 *       wrong role → 403.</li>
 * </ol>
 * The rules follow the frontend's pages: clients get the work pages (sandboxes, SQL, risk
 * check, dashboard); data sources, creating users and heap dumps are for admins only.
 * <p>
 * No sessions or cookies are used (every request carries its token), so CSRF protection,
 * which guards cookie-based logins, is switched off.
 */
@Slf4j
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Only for local development. Set JWT_SECRET (32+ characters) anywhere else. */
    public static final String DEV_JWT_SECRET = "shadowbase-local-dev-jwt-secret-change-me-0123456789";

    private static final String ADMIN = "ADMIN";
    private static final String CLIENT = "CLIENT";
    private static final String SERVICE = "SERVICE";

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            SandboxAccessRules sandboxAccess,
            @Value("${shadowbase.security.service-key:}") String serviceKey) throws Exception {

        if (serviceKey == null || serviceKey.isBlank()) {
            log.warn("shadowbase.security.service-key is empty: the replayer cannot call the backend.");
        }

        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // ---- Open to everyone ----
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/ping").permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                // API documentation (Swagger UI). Reading the docs is open; calling a protected
                // endpoint from Swagger still needs a token ("Authorize" button).
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                // The WebSocket checks the token itself (browsers can't send headers there):
                // see JwtHandshakeInterceptor.
                .requestMatchers("/ws/**").permitAll()
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                // ---- Admin only ----
                .requestMatchers("/api/datasources", "/api/datasources/**").hasRole(ADMIN)
                .requestMatchers("/api/sandboxes/*/containers/*/datasource", "/api/sandboxes/*/containers/*/datasource/**").hasRole(ADMIN)
                .requestMatchers(HttpMethod.POST, "/api/users").hasRole(ADMIN)
                .requestMatchers(HttpMethod.DELETE, "/api/users/*").hasRole(ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/users/*/password").hasRole(ADMIN)
                .requestMatchers("/api/heap-dumps/**").hasRole(ADMIN)

                // ---- What the replayer may do (plus people, where the UI needs it) ----
                .requestMatchers(HttpMethod.POST, "/api/metrics/record").hasAnyRole(SERVICE, ADMIN)
                .requestMatchers(HttpMethod.POST, "/api/analysis/column-usage", "/api/analysis/column-usage/batch").hasAnyRole(SERVICE, ADMIN, CLIENT)
                .requestMatchers(HttpMethod.GET, "/api/users", "/api/users/**").hasAnyRole(SERVICE, ADMIN, CLIENT)

                // ---- Sandboxes: clients only their own (see SandboxAccessRules) ----
                // Admins: all. Replayer: read only. Clients: sandboxes whose owner is the user
                // in their login token (otherwise 403).
                .requestMatchers("/api/sandboxes/user/{userId}").access(sandboxAccess.ownSandboxList())
                .requestMatchers("/api/sandboxes/{sandboxId}", "/api/sandboxes/{sandboxId}/**").access(sandboxAccess.ownSandbox())

                // ---- Everything else under /api: any signed-in person ----
                .requestMatchers("/api/**").hasAnyRole(ADMIN, CLIENT)
                .anyRequest().authenticated())
            .addFilterBefore(new ServiceKeyAuthenticationFilter(serviceKey), BearerTokenAuthenticationFilter.class)
            .oauth2ResourceServer(oauth -> oauth
                .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(rolesFromToken())))
            // Plain JSON answers instead of empty pages, so the frontend can show the message.
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, ex) ->
                        writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized",
                                "Please sign in (missing or expired login token)."))
                .accessDeniedHandler((request, response, ex) ->
                        writeJson(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                                "Your role is not allowed to do this.")));

        return http.build();
    }

    /** Reads the token's "roles" claim (e.g. ["ADMIN"]) as Spring roles (ROLE_ADMIN). */
    private JwtAuthenticationConverter rolesFromToken() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(JwtService.ROLES_CLAIM);
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }

    private static void writeJson(HttpServletResponse response, int status, String error, String message)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(String.format(
                "{\"status\":%d,\"error\":\"%s\",\"message\":\"%s\"}", status, error, message));
    }

    // ---------------- Beans used by the login ----------------

    /** Hashes passwords with BCrypt (slow on purpose, so stolen hashes are hard to crack). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** The secret that signs and checks login tokens (HMAC-SHA256). */
    @Bean
    public SecretKey jwtSecretKey(@Value("${shadowbase.security.jwt-secret:" + DEV_JWT_SECRET + "}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("shadowbase.security.jwt-secret (JWT_SECRET) must be at least 32 characters.");
        }
        if (DEV_JWT_SECRET.equals(secret)) {
            log.warn("Using the built-in development JWT secret. Set JWT_SECRET before running anywhere shared.");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        return NimbusJwtDecoder.withSecretKey(jwtSecretKey).macAlgorithm(MacAlgorithm.HS256).build();
    }
}
