package com.shadowbase.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Body for changing a password.
 * <ul>
 *   <li>{@code POST /api/auth/password} (your own): { "currentPassword": "...", "newPassword": "..." }</li>
 *   <li>{@code PUT /api/users/{id}/password} (admin reset): { "newPassword": "..." }</li>
 * </ul>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChangePasswordRequest {
    private String currentPassword;
    private String newPassword;
}
