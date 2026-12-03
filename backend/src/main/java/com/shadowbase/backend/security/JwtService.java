package com.shadowbase.backend.security;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;

/**
 * Creates the login token (a JWT) that the frontend sends with every request as
 * {@code Authorization: Bearer <token>}.
 * <p>
 * A JWT is a small signed text: anyone can read what is inside, but only the backend (which
 * knows the secret, see {@code shadowbase.security.jwt-secret}) can create one or change it.
 * Ours contains:
 * <ul>
 *   <li>{@code sub}   — the user's email</li>
 *   <li>{@code uid}   — the user's ID (so the frontend knows whose sandboxes to show)</li>
 *   <li>{@code roles} — e.g. ["ADMIN"]; SecurityConfig turns this into ROLE_ADMIN</li>
 *   <li>{@code exp}   — when it stops working (default 8 hours after login)</li>
 * </ul>
 */
@Service
public class JwtService {

    /** Name of the claim that holds the roles (read again in SecurityConfig). */
    public static final String ROLES_CLAIM = "roles";
    public static final String USER_ID_CLAIM = "uid";
    public static final String ISSUER = "shadowbase";

    private final JwtEncoder jwtEncoder;
    private final Duration tokenLifetime;

    public JwtService(JwtEncoder jwtEncoder,
                      @Value("${shadowbase.security.token-hours:8}") long tokenHours) {
        this.jwtEncoder = jwtEncoder;
        this.tokenLifetime = Duration.ofHours(Math.max(1, tokenHours));
    }

    /** The token text and when it expires. */
    public record IssuedToken(String token, Instant expiresAt) {}

    /** Creates a signed token for this user. */
    public IssuedToken issueToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(tokenLifetime);
        UserRole role = user.getRole() != null ? user.getRole() : UserRole.CLIENT;

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(user.getEmailId())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(USER_ID_CLAIM, String.valueOf(user.getId()))
                .claim(ROLES_CLAIM, List.of(role.name()))
                .build();

        // HS256 = signed with the shared secret (see SecurityConfig.jwtSecretKey).
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, expiresAt);
    }
}
