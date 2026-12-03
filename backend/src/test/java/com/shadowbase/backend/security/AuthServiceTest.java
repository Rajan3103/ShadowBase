package com.shadowbase.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.Repository.UserRepository;

/**
 * Login checks: right / wrong password, unknown email, and upgrading old plain-text passwords.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtService jwtService;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, encoder, jwtService);
    }

    private User user(String password) {
        return User.builder().id(UUID.randomUUID()).emailId("admin@shadowbase.dev")
                .password(password).role(UserRole.ADMIN).build();
    }

    @Test
    void correctPasswordReturnsAToken() {
        User admin = user(encoder.encode("admin123"));
        when(userRepository.findByEmailId("admin@shadowbase.dev")).thenReturn(Optional.of(admin));
        when(jwtService.issueToken(admin)).thenReturn(new JwtService.IssuedToken("tok", Instant.now()));

        // Email is matched without spaces and without caring about upper / lower case.
        AuthService.LoginResult result = authService.login("  Admin@ShadowBase.dev ", "admin123");

        assertEquals("tok", result.token().token());
        assertEquals(admin, result.user());
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameError() {
        when(userRepository.findByEmailId("admin@shadowbase.dev")).thenReturn(Optional.of(user(encoder.encode("admin123"))));
        when(userRepository.findByEmailId("nobody@x.dev")).thenReturn(Optional.empty());

        BadCredentialsException wrong = assertThrows(BadCredentialsException.class,
                () -> authService.login("admin@shadowbase.dev", "nope"));
        BadCredentialsException unknown = assertThrows(BadCredentialsException.class,
                () -> authService.login("nobody@x.dev", "admin123"));

        assertEquals(wrong.getMessage(), unknown.getMessage());
    }

    @Test
    void emptyInputIsRejected() {
        assertThrows(BadCredentialsException.class, () -> authService.login("", "x"));
        assertThrows(BadCredentialsException.class, () -> authService.login("a@b.c", ""));
        assertThrows(BadCredentialsException.class, () -> authService.login(null, null));
    }

    @Test
    void oldPlainTextPasswordWorksOnceAndIsReplacedByAHash() {
        User legacy = user("oldplain");
        when(userRepository.findByEmailId("admin@shadowbase.dev")).thenReturn(Optional.of(legacy));
        when(jwtService.issueToken(any())).thenReturn(new JwtService.IssuedToken("tok", Instant.now()));

        authService.login("admin@shadowbase.dev", "oldplain");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertTrue(AuthService.isBcryptHash(saved.getValue().getPassword()));
        assertTrue(encoder.matches("oldplain", saved.getValue().getPassword()));
    }

    @Test
    void wrongPlainTextPasswordIsNotUpgraded() {
        when(userRepository.findByEmailId("admin@shadowbase.dev")).thenReturn(Optional.of(user("oldplain")));

        assertThrows(BadCredentialsException.class, () -> authService.login("admin@shadowbase.dev", "guess"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void recognisesBcryptHashes() {
        assertTrue(AuthService.isBcryptHash(encoder.encode("x")));
        assertFalse(AuthService.isBcryptHash("plain-password"));
    }
}
