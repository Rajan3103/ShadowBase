package com.shadowbase.backend.Entity;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * JPA entity representing a user account in ShadowBase.
 * <p>
 * Holds user authentication and identity credentials, and acts as the owner
 * for provisioned sandboxes and data source connections.
 */
@Entity
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "users")
public class User {

    /**
     * Primary unique identifier for the user account.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * Unique email address used as username/login identifier.
     */
    @Column(name = "email_id", nullable = false, unique = true)
    private String emailId;

    /**
     * Hashed user account password (BCrypt). Older rows may still hold plain text; they are
     * hashed the first time that user logs in (see AuthService).
     */
    @Column(name = "password", nullable = false)
    private String password;

    /**
     * What the user may do: ADMIN or CLIENT (see {@link UserRole}). New users are clients.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    @Builder.Default
    private UserRole role = UserRole.CLIENT;

    /**
     * Timestamp when the user account was registered.
     */
    @CreationTimestamp
    @Column(nullable = false)
    private LocalDateTime createAt;

    /**
     * Timestamp when the user account details were last updated.
     */
    @UpdateTimestamp
    @Column(nullable = true)
    private LocalDateTime updatedAt;

    /**
     * Safety net: a user saved without a role becomes a CLIENT (the column can't be empty).
     */
    @PrePersist
    void defaultRole() {
        if (role == null) {
            role = UserRole.CLIENT;
        }
    }
}
