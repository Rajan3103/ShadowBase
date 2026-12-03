package com.shadowbase.backend.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Lets the Stream Replayer call the backend. The replayer is a program, not a person, so it
 * can't log in: instead it sends a shared secret in the header
 * {@code X-ShadowBase-Service-Key} (the same value as {@code shadowbase.security.service-key}).
 * <ul>
 *   <li>Right key → the request is signed in as "replayer" with the role SERVICE.</li>
 *   <li>Wrong key → 401 straight away.</li>
 *   <li>No header → nothing happens here; the normal login token check runs next.</li>
 * </ul>
 * This class is created inside SecurityConfig (not as a @Component), so it only runs once,
 * inside the security filter chain.
 */
public class ServiceKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-ShadowBase-Service-Key";
    public static final String SERVICE_ROLE = "ROLE_SERVICE";

    private final byte[] expectedKey;

    public ServiceKeyAuthenticationFilter(String serviceKey) {
        this.expectedKey = (serviceKey == null || serviceKey.isBlank())
                ? null
                : serviceKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String sentKey = request.getHeader(HEADER);
        if (sentKey == null) {
            chain.doFilter(request, response); // not the replayer: check the login token instead
            return;
        }

        // MessageDigest.isEqual takes the same time whatever the input, so the key can't be
        // guessed character by character from response times.
        boolean valid = expectedKey != null
                && MessageDigest.isEqual(expectedKey, sentKey.getBytes(StandardCharsets.UTF_8));
        if (!valid) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Invalid service key\"}");
            return;
        }

        UsernamePasswordAuthenticationToken replayer = new UsernamePasswordAuthenticationToken(
                "replayer", null, List.of(new SimpleGrantedAuthority(SERVICE_ROLE)));
        SecurityContextHolder.getContext().setAuthentication(replayer);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext(); // never leak the sign-in to the next request
        }
    }
}
