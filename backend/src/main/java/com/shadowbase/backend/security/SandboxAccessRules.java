package com.shadowbase.backend.security;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import com.shadowbase.backend.Repository.SandboxRepository;

/**
 * "Is this your sandbox?" — used by SecurityConfig for every sandbox address.
 * <ul>
 *   <li><b>ADMIN</b>: every sandbox.</li>
 *   <li><b>SERVICE</b> (the replayer): may read any sandbox (to find its database), never change one.</li>
 *   <li><b>CLIENT</b>: only sandboxes they own (the sandbox's user = the "uid" in their token).</li>
 * </ul>
 * A sandbox that doesn't exist is let through, so the controller answers the usual 404.
 */
@Component
public class SandboxAccessRules {

    private final SandboxRepository sandboxRepository;

    public SandboxAccessRules(SandboxRepository sandboxRepository) {
        this.sandboxRepository = sandboxRepository;
    }

    /** For /api/sandboxes/{sandboxId} and everything below it. */
    public AuthorizationManager<RequestAuthorizationContext> ownSandbox() {
        return (authentication, context) -> decide(authentication, context, () -> {
            UUID sandboxId = parseUuid(context.getVariables().get("sandboxId"));
            if (sandboxId == null) {
                return false; // not a sandbox ID: a client gets nothing
            }
            if (!sandboxRepository.existsById(sandboxId)) {
                return true; // let the controller answer 404
            }
            Optional<UUID> owner = sandboxRepository.findOwnerIdById(sandboxId);
            Optional<UUID> caller = CurrentUser.userId(authentication.get());
            return owner.isPresent() && owner.equals(caller);
        });
    }

    /** For /api/sandboxes/user/{userId}: a client may only list their own sandboxes. */
    public AuthorizationManager<RequestAuthorizationContext> ownSandboxList() {
        return (authentication, context) -> decide(authentication, context, () -> {
            UUID requested = parseUuid(context.getVariables().get("userId"));
            return requested != null && Optional.of(requested).equals(CurrentUser.userId(authentication.get()));
        });
    }

    /** The shared part: admins yes, the replayer only for reading, clients only if clientCheck says so. */
    private static AuthorizationResult decide(Supplier<? extends Authentication> authentication,
                                              RequestAuthorizationContext context,
                                              Supplier<Boolean> clientCheck) {
        Authentication auth = authentication.get();
        if (auth == null || !auth.isAuthenticated()) {
            return new AuthorizationDecision(false);
        }
        if (CurrentUser.hasRole(auth, "ADMIN")) {
            return new AuthorizationDecision(true);
        }
        if (CurrentUser.hasRole(auth, "SERVICE")) {
            return new AuthorizationDecision(HttpMethod.GET.matches(context.getRequest().getMethod()));
        }
        if (CurrentUser.hasRole(auth, "CLIENT")) {
            return new AuthorizationDecision(clientCheck.get());
        }
        return new AuthorizationDecision(false);
    }

    private static UUID parseUuid(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
