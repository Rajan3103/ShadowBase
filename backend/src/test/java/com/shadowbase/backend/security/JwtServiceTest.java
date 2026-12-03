package com.shadowbase.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;

/**
 * A token made by JwtService can be read back with the same secret (and not with another one).
 */
class JwtServiceTest {

    private final SecurityConfig config = new SecurityConfig();
    private final SecretKey key = config.jwtSecretKey(SecurityConfig.DEV_JWT_SECRET);
    private final JwtService jwtService = new JwtService(config.jwtEncoder(key), 8);
    private final JwtDecoder decoder = config.jwtDecoder(key);

    @Test
    void tokenCarriesEmailUserIdAndRole() {
        UUID id = UUID.randomUUID();
        User user = User.builder().id(id).emailId("client@shadowbase.dev").role(UserRole.CLIENT).build();

        JwtService.IssuedToken issued = jwtService.issueToken(user);
        Jwt jwt = decoder.decode(issued.token());

        assertEquals("client@shadowbase.dev", jwt.getSubject());
        assertEquals(id.toString(), jwt.getClaimAsString(JwtService.USER_ID_CLAIM));
        assertEquals(List.of("CLIENT"), jwt.getClaimAsStringList(JwtService.ROLES_CLAIM));
        // Expires about 8 hours from now.
        Duration lifetime = Duration.between(Instant.now(), issued.expiresAt());
        assertTrue(lifetime.toMinutes() > 7 * 60 && lifetime.toMinutes() <= 8 * 60);
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        SecretKey otherKey = config.jwtSecretKey("another-secret-that-is-at-least-32-characters!");
        String foreignToken = new JwtService(config.jwtEncoder(otherKey), 8)
                .issueToken(User.builder().id(UUID.randomUUID()).emailId("x@y.dev").build())
                .token();

        assertThrows(JwtException.class, () -> decoder.decode(foreignToken));
    }

    @Test
    void tooShortSecretIsRefused() {
        assertThrows(IllegalStateException.class, () -> config.jwtSecretKey("short"));
    }
}
