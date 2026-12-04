package com.shadowbase.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.Repository.UserRepository;

/**
 * Deleting users, admin password resets and changing your own password.
 */
@ExtendWith(MockitoExtension.class)
class UserAccountManagementTest {

    @Mock
    private UserRepository userRepository;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private UserServiceImpl userService;

    private final UUID adminId = UUID.randomUUID();
    private final UUID clientId = UUID.randomUUID();
    private User client;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(userRepository, encoder);
        client = User.builder().id(clientId).emailId("client@x.dev").role(UserRole.CLIENT)
                .password(encoder.encode("client123")).build();
    }

    // ---- delete ----

    @Test
    void adminDeletesAClient() {
        when(userRepository.findById(clientId)).thenReturn(Optional.of(client));
        userService.deleteUser(clientId, adminId);
        verify(userRepository).delete(client);
    }

    @Test
    void cannotDeleteYourself() {
        when(userRepository.findById(adminId)).thenReturn(Optional.of(
                User.builder().id(adminId).role(UserRole.ADMIN).build()));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> userService.deleteUser(adminId, adminId));
        assertTrue(e.getMessage().contains("your own"));
        verify(userRepository, never()).delete(any());
    }

    @Test
    void cannotDeleteTheLastAdmin() {
        UUID lastAdmin = UUID.randomUUID();
        when(userRepository.findById(lastAdmin)).thenReturn(Optional.of(
                User.builder().id(lastAdmin).role(UserRole.ADMIN).build()));
        when(userRepository.countByRole(UserRole.ADMIN)).thenReturn(1L);
        assertThrows(IllegalStateException.class, () -> userService.deleteUser(lastAdmin, adminId));
    }

    @Test
    void userWhoOwnsSandboxesGivesAClearMessage() {
        when(userRepository.findById(clientId)).thenReturn(Optional.of(client));
        doThrow(new DataIntegrityViolationException("fk")).when(userRepository).flush();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> userService.deleteUser(clientId, adminId));
        assertTrue(e.getMessage().contains("owns sandboxes"));
    }

    // ---- admin reset ----

    @Test
    void adminResetStoresAHash() {
        when(userRepository.findById(clientId)).thenReturn(Optional.of(client));
        userService.resetPassword(clientId, "brand-new-1");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertTrue(encoder.matches("brand-new-1", saved.getValue().getPassword()));
    }

    @Test
    void tooShortPasswordIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> userService.resetPassword(clientId, "123"));
    }

    // ---- change your own ----

    @Test
    void changeOwnPasswordNeedsTheCurrentOne() {
        when(userRepository.findById(clientId)).thenReturn(Optional.of(client));

        IllegalArgumentException wrong = assertThrows(IllegalArgumentException.class,
                () -> userService.changeOwnPassword(clientId, "guess", "brand-new-1"));
        assertEquals("The current password is wrong.", wrong.getMessage());

        userService.changeOwnPassword(clientId, "client123", "brand-new-1");
        assertTrue(encoder.matches("brand-new-1", client.getPassword()));
    }

    @Test
    void oldPlainTextPasswordCountsAsCurrent() {
        client.setPassword("oldplain");
        when(userRepository.findById(clientId)).thenReturn(Optional.of(client));
        userService.changeOwnPassword(clientId, "oldplain", "brand-new-1");
        assertTrue(encoder.matches("brand-new-1", client.getPassword()));
    }

    @Test
    void newPasswordMustDiffer() {
        when(userRepository.findById(clientId)).thenReturn(Optional.of(client));
        assertThrows(IllegalArgumentException.class,
                () -> userService.changeOwnPassword(clientId, "client123", "client123"));
    }
}
