package com.shadowbase.backend.Entity;

/**
 * What a user account may do. Stored as text ("ADMIN" / "CLIENT") in the users.role column
 * and put into the login token, so Spring Security can check it on every request.
 * <ul>
 *   <li>{@code ADMIN}  — everything, including data sources, creating users and heap dumps</li>
 *   <li>{@code CLIENT} — the work pages: sandboxes, SQL, risk checks, dashboard</li>
 * </ul>
 * (The replayer is not a user: it signs in with a service key and gets the role SERVICE.)
 */
public enum UserRole {
    ADMIN,
    CLIENT
}
