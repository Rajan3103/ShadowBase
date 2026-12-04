package com.shadowbase.backend.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.shadowbase.backend.dto.LoginRequest;
import com.shadowbase.backend.dto.ChangePasswordRequest;
import com.shadowbase.backend.dto.LoginResponse;
import com.shadowbase.backend.dto.UserResponse;
import com.shadowbase.backend.security.AuthService;
import com.shadowbase.backend.security.JwtService;
import com.shadowbase.backend.service.UserService;

/**
 * Login endpoints.
 * <ul>
 *   <li>{@code POST /api/auth/login} — email + password → token (open to everyone)</li>
 *   <li>{@code GET  /api/auth/me}    — who the current token belongs to</li>
 *   <li>{@code GET  /api/auth/ping}  — "is the backend up?" without logging in (sidebar status)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;

    public AuthController(AuthService authService, UserService userService) {
        this.authService = authService;
        this.userService = userService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody(required = false) LoginRequest request) {
        try {
            AuthService.LoginResult result = authService.login(
                    request != null ? request.getEmail() : null,
                    request != null ? request.getPassword() : null);
            UserResponse user = userService.getUserById(result.user().getId());
            return ResponseEntity.ok(LoginResponse.builder()
                    .token(result.token().token())
                    .tokenType("Bearer")
                    .expiresAt(result.token().expiresAt().toEpochMilli())
                    .user(user)
                    .build());
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", 401, "error", "Unauthorized", "message", e.getMessage()));
        }
    }

    /** The user behind the token. (Spring has already checked the token before this runs.) */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal Jwt jwt) {
        UUID id = UUID.fromString(jwt.getClaimAsString(JwtService.USER_ID_CLAIM));
        return ResponseEntity.ok(userService.getUserById(id));
    }

    /**
     * Changes your own password: { "currentPassword": "...", "newPassword": "..." }.
     * Wrong current password or a too-short new one → 400 with a message.
     */
    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal Jwt jwt,
                                               @RequestBody ChangePasswordRequest request) {
        UUID id = UUID.fromString(jwt.getClaimAsString(JwtService.USER_ID_CLAIM));
        userService.changeOwnPassword(id,
                request != null ? request.getCurrentPassword() : null,
                request != null ? request.getNewPassword() : null);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/ping")
    public Map<String, String> ping() {
        return Map.of("status", "ok");
    }
}
