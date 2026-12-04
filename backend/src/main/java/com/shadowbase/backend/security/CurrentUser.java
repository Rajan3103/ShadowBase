package com.shadowbase.backend.security;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Small helpers to ask "who is calling?" inside a request.
 * <p>
 * The answer comes from the login token that SecurityConfig already checked. When there is no
 * token (unit tests that call a controller directly, or the replayer with its service key),
 * these return empty / false, so the code just behaves as before.
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** The signed-in person's user ID (from the token's "uid" claim), if a person is signed in. */
    public static Optional<UUID> userId() {
        return userId(SecurityContextHolder.getContext().getAuthentication());
    }

    /** Same as {@link #userId()}, for a given Authentication. */
    public static Optional<UUID> userId(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwt) {
            String uid = jwt.getToken().getClaimAsString(JwtService.USER_ID_CLAIM);
            try {
                return Optional.ofNullable(uid).map(UUID::fromString);
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /** True if the caller has this role, e.g. hasRole(auth, "ADMIN"). */
    public static boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
    }

    /** The user ID of the caller, but only if the caller is a CLIENT (not an admin). */
    public static Optional<UUID> clientUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return hasRole(authentication, "CLIENT") ? userId(authentication) : Optional.empty();
    }
}
