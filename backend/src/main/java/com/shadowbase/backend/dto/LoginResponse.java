package com.shadowbase.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Answer of {@code POST /api/auth/login}.
 * <pre>
 * { "token": "eyJ...", "tokenType": "Bearer", "expiresAt": 1764590400000,
 *   "user": { "id": "...", "emailId": "admin@shadowbase.dev", "role": "ADMIN", ... } }
 * </pre>
 * The frontend sends the token back on every request as {@code Authorization: Bearer <token>}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {
    private String token;
    private String tokenType;
    /** When the token stops working, in milliseconds since 1970 (like JavaScript's Date.now()). */
    private long expiresAt;
    private UserResponse user;
}
