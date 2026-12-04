package com.shadowbase.backend.security;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Repository.UserRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Checks an email + password and, if they are right, creates a login token.
 */
@Slf4j
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /** The logged-in user and their token. */
    public record LoginResult(User user, JwtService.IssuedToken token) {}

    /**
     * Logs a user in.
     *
     * @throws BadCredentialsException with the same message for "no such email" and "wrong
     *         password", so the answer doesn't reveal which emails exist
     */
    @Transactional
    public LoginResult login(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isEmpty()) {
            throw new BadCredentialsException("Wrong email or password.");
        }
        User user = userRepository.findByEmailId(email.trim().toLowerCase())
                .orElseThrow(() -> new BadCredentialsException("Wrong email or password."));

        if (!passwordMatches(user, password)) {
            throw new BadCredentialsException("Wrong email or password.");
        }
        return new LoginResult(user, jwtService.issueToken(user));
    }

    /**
     * Compares the password with the stored one.
     * Accounts created before passwords were hashed still hold plain text: if that plain text
     * matches, we replace it with a BCrypt hash right away ("upgrade on login").
     */
    private boolean passwordMatches(User user, String password) {
        String stored = user.getPassword();
        if (stored == null || stored.isEmpty()) {
            return false;
        }
        if (isBcryptHash(stored)) {
            return passwordEncoder.matches(password, stored);
        }
        // Old plain-text password.
        if (!stored.equals(password)) {
            return false;
        }
        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);
        log.info("Upgraded the plain-text password of {} to a BCrypt hash.", user.getEmailId());
        return true;
    }

    /** BCrypt hashes look like "$2a$10$..." (or $2b$ / $2y$). */
    public static boolean isBcryptHash(String value) {
        return value.length() == 60 && value.matches("^\\$2[aby]\\$\\d{2}\\$.*");
    }
}
