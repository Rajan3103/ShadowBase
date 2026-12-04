package com.shadowbase.backend.service;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.Exception.ResourceNotFoundException;
import com.shadowbase.backend.Repository.UserRepository;
import com.shadowbase.backend.dto.CreateUserRequest;
import com.shadowbase.backend.dto.UserResponse;
import com.shadowbase.backend.security.AuthService;

import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of {@link UserService}.
 */
@Slf4j
@Service
public class UserServiceImpl implements UserService {

    public static final UUID DEMO_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final String DEMO_USER_EMAIL = "demo@shadowbase.local";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /** For unit tests: uses a plain BCrypt encoder. */
    public UserServiceImpl(UserRepository userRepository) {
        this(userRepository, new BCryptPasswordEncoder());
    }

    // Two constructors exist, so @Autowired tells Spring to use this one (with the shared
    // PasswordEncoder bean from SecurityConfig). Passwords are always stored hashed.
    @Autowired
    public UserServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        List<User> users = userRepository.findAll();
        if (users.isEmpty()) {
            return List.of(getOrCreateDemoUser());
        }
        return users.stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserById(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("User ID must not be null");
        }
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + id));
        return toResponse(user);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        if (request == null || request.getEmailId() == null || request.getEmailId().trim().isEmpty()) {
            throw new IllegalArgumentException("Email address must not be blank");
        }

        String email = request.getEmailId().trim().toLowerCase();

        // Return existing user if email is already registered
        return userRepository.findByEmailId(email)
                .map(this::toResponse)
                .orElseGet(() -> {
                    String password = (request.getPassword() != null && !request.getPassword().isBlank())
                            ? request.getPassword()
                            : "shadowbase";

                    // Never store the plain password: save its BCrypt hash.
                    User newUser = User.builder()
                            .emailId(email)
                            .password(passwordEncoder.encode(password))
                            .role(parseRole(request.getRole()))
                            .build();

                    User saved = userRepository.save(newUser);
                    log.info("Created new user: {} (ID: {})", saved.getEmailId(), saved.getId());
                    return toResponse(saved);
                });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public UserResponse getOrCreateDemoUser() {
        return userRepository.findById(DEMO_USER_ID)
                .map(this::toResponse)
                .orElseGet(() -> {
                    User demoUser = User.builder()
                            .id(DEMO_USER_ID)
                            .emailId(DEMO_USER_EMAIL)
                            .password(passwordEncoder.encode("demo123"))
                            .role(UserRole.CLIENT)
                            .build();
                    User saved = userRepository.save(demoUser);
                    log.info("Provisioned default demo user: {} (ID: {})", saved.getEmailId(), saved.getId());
                    return toResponse(saved);
                });
    }

    /** Shortest password we accept (the frontend checks the same). */
    static final int MIN_PASSWORD_LENGTH = 6;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void deleteUser(UUID id, UUID currentUserId) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + id));
        if (id.equals(currentUserId)) {
            throw new IllegalStateException("You cannot delete your own account.");
        }
        if (user.getRole() == UserRole.ADMIN && userRepository.countByRole(UserRole.ADMIN) <= 1) {
            throw new IllegalStateException("You cannot delete the last admin account.");
        }
        try {
            userRepository.delete(user);
            userRepository.flush(); // run the DELETE now, so a foreign-key problem shows up here
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException(
                    "This user still owns sandboxes. Delete their sandboxes first, then the user.");
        }
        log.info("Deleted user {} ({})", user.getEmailId(), id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void resetPassword(UUID id, String newPassword) {
        checkNewPassword(newPassword);
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + id));
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        log.info("Password of {} was reset by an admin", user.getEmailId());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void changeOwnPassword(UUID userId, String currentPassword, String newPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + userId));
        if (currentPassword == null || !matchesStoredPassword(currentPassword, user.getPassword())) {
            throw new IllegalArgumentException("The current password is wrong.");
        }
        checkNewPassword(newPassword);
        if (newPassword.equals(currentPassword)) {
            throw new IllegalArgumentException("The new password must be different from the current one.");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        log.info("{} changed their password", user.getEmailId());
    }

    private static void checkNewPassword(String newPassword) {
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "The new password needs at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
    }

    /** BCrypt hash, or an old plain-text password (accounts created before hashing). */
    private boolean matchesStoredPassword(String password, String stored) {
        if (stored == null) {
            return false;
        }
        boolean bcrypt = AuthService.isBcryptHash(stored);
        return bcrypt ? passwordEncoder.matches(password, stored) : stored.equals(password);
    }

    /**
     * Turns "admin" / "CLIENT" / null into a role. Empty means CLIENT; anything else is an error.
     */
    static UserRole parseRole(String role) {
        if (role == null || role.isBlank()) {
            return UserRole.CLIENT;
        }
        try {
            return UserRole.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Role must be ADMIN or CLIENT, not: " + role);
        }
    }

    private UserResponse toResponse(User user) {
        UserRole role = user.getRole() != null ? user.getRole() : UserRole.CLIENT;
        return UserResponse.builder()
                .id(user.getId())
                .emailId(user.getEmailId())
                .role(role.name())
                .createdAt(user.getCreateAt())
                .updatedAt(user.getUpdatedAt())
                .build();
    }
}
