package com.shadowbase.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.Repository.SandboxRepository;
import com.shadowbase.backend.controller.SandboxController;
import com.shadowbase.backend.controller.UserController;
import com.shadowbase.backend.dto.CreateSandboxRequest;
import com.shadowbase.backend.dto.SandboxResponse;
import com.shadowbase.backend.service.SandboxService;
import com.shadowbase.backend.service.UserService;

/**
 * Clients may only use their own sandboxes; admins may use all; the replayer may only read.
 * Real HTTP requests through the real SecurityConfig + SandboxAccessRules; the services and
 * the repository are Mockito fakes.
 */
@WebMvcTest(controllers = {SandboxController.class, UserController.class})
@Import({SecurityConfig.class, JwtService.class, SandboxAccessRules.class})
@TestPropertySource(properties = "shadowbase.security.service-key=test-service-key")
class SandboxOwnershipTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SandboxService sandboxService;
    @MockitoBean
    private SandboxRepository sandboxRepository;
    @MockitoBean
    private UserService userService;

    private final UUID clientId = UUID.randomUUID();
    private final UUID otherUserId = UUID.randomUUID();
    private final UUID ownSandbox = UUID.randomUUID();
    private final UUID otherSandbox = UUID.randomUUID();
    private String clientToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        clientToken = "Bearer " + jwtService.issueToken(
                User.builder().id(clientId).emailId("client@x.dev").role(UserRole.CLIENT).build()).token();
        adminToken = "Bearer " + jwtService.issueToken(
                User.builder().id(UUID.randomUUID()).emailId("admin@x.dev").role(UserRole.ADMIN).build()).token();

        when(sandboxRepository.existsById(ownSandbox)).thenReturn(true);
        when(sandboxRepository.existsById(otherSandbox)).thenReturn(true);
        when(sandboxRepository.findOwnerIdById(ownSandbox)).thenReturn(Optional.of(clientId));
        when(sandboxRepository.findOwnerIdById(otherSandbox)).thenReturn(Optional.of(otherUserId));
        when(sandboxService.getSandbox(any())).thenReturn(SandboxResponse.builder().containers(List.of()).build());
        when(sandboxService.listSandboxesByUser(any())).thenReturn(List.of());
        when(sandboxService.createSandbox(any())).thenReturn(SandboxResponse.builder().build());
    }

    @Test
    void clientCanUseOwnSandboxButNotSomeoneElses() throws Exception {
        mvc.perform(get("/api/sandboxes/" + ownSandbox).header("Authorization", clientToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/sandboxes/" + otherSandbox).header("Authorization", clientToken))
                .andExpect(status().isForbidden());
        // Also for deeper addresses (containers, SQL, schema, seeding...) and for changes.
        mvc.perform(get("/api/sandboxes/" + otherSandbox + "/containers").header("Authorization", clientToken))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/sandboxes/" + otherSandbox).header("Authorization", clientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanUseEverySandbox() throws Exception {
        mvc.perform(get("/api/sandboxes/" + otherSandbox).header("Authorization", adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void clientCanOnlyListOwnSandboxes() throws Exception {
        mvc.perform(get("/api/sandboxes/user/" + clientId).header("Authorization", clientToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/sandboxes/user/" + otherUserId).header("Authorization", clientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void replayerMayReadButNotChangeSandboxes() throws Exception {
        mvc.perform(get("/api/sandboxes/" + otherSandbox + "/containers")
                        .header(ServiceKeyAuthenticationFilter.HEADER, "test-service-key"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/sandboxes/" + otherSandbox + "/stop")
                        .header(ServiceKeyAuthenticationFilter.HEADER, "test-service-key"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownSandboxGivesTheControllersAnswerNot403() throws Exception {
        UUID missing = UUID.randomUUID(); // existsById → false (Mockito default)
        mvc.perform(get("/api/sandboxes/" + missing).header("Authorization", clientToken))
                .andExpect(status().isOk()); // the (fake) service answers; a real one would give 404
    }

    @Test
    void clientAlwaysCreatesSandboxesForThemselves() throws Exception {
        mvc.perform(post("/api/sandboxes").header("Authorization", clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"mine\",\"userId\":\"" + otherUserId + "\"}"))
                .andExpect(status().isCreated());

        ArgumentCaptor<CreateSandboxRequest> sent = ArgumentCaptor.forClass(CreateSandboxRequest.class);
        verify(sandboxService).createSandbox(sent.capture());
        assertEquals(clientId, sent.getValue().getUserId());
    }

    @Test
    void onlyAdminsDeleteUsersOrResetPasswords() throws Exception {
        mvc.perform(delete("/api/users/" + otherUserId).header("Authorization", clientToken))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/" + otherUserId).header("Authorization", adminToken))
                .andExpect(status().isNoContent());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/users/" + otherUserId + "/password").header("Authorization", clientToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"secret99\"}"))
                .andExpect(status().isForbidden());
    }
}
