package com.shadowbase.backend.security;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.Repository.UserRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Creates the two demo accounts when the backend starts (only if they don't exist yet):
 * <ul>
 *   <li>admin@shadowbase.dev / admin123  — ADMIN</li>
 *   <li>client@shadowbase.dev / client123 — CLIENT</li>
 * </ul>
 * These match the demo accounts shown on the frontend's login page.
 * Turn this off with {@code SHADOWBASE_DEMO_ACCOUNTS=false} anywhere that isn't a demo.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "shadowbase.security.demo-accounts", havingValue = "true", matchIfMissing = true)
public class DemoAccountsInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoAccountsInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            create("admin@shadowbase.dev", "admin123", UserRole.ADMIN);
            create("client@shadowbase.dev", "client123", UserRole.CLIENT);
        } catch (RuntimeException e) {
            // e.g. the users table is missing: log it, but don't stop the backend from starting.
            log.error("Could not create the demo accounts: {}", e.getMessage());
        }
    }

    private void create(String email, String password, UserRole role) {
        if (userRepository.findByEmailId(email).isPresent()) {
            return;
        }
        userRepository.save(User.builder()
                .emailId(email)
                .password(passwordEncoder.encode(password))
                .role(role)
                .build());
        log.warn("Created demo account {} ({}). Disable with SHADOWBASE_DEMO_ACCOUNTS=false outside demos.", email, role);
    }
}
