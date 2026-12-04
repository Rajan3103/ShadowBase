package com.shadowbase.backend.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.shadowbase.backend.Entity.User;
import com.shadowbase.backend.Entity.UserRole;
import com.shadowbase.backend.controller.AuthController;
import com.shadowbase.backend.controller.DataSourceController;
import com.shadowbase.backend.controller.MetricsController;
import com.shadowbase.backend.controller.UserController;
import com.shadowbase.backend.dto.MetricsSummaryResponse;
import com.shadowbase.backend.dto.UserResponse;
import com.shadowbase.backend.service.DataSourceService;
import com.shadowbase.backend.service.MetricsService;
import com.shadowbase.backend.service.UserService;

/**
 * Runs real HTTP requests through the real SecurityConfig (no database, no Docker) and checks
 * who gets in: nobody → 401, wrong role → 403, right role → 200.
 * The services behind the controllers are Mockito fakes; only the security rules are real.
 */
@WebMvcTest(controllers = {AuthController.class, MetricsController.class, DataSourceController.class, UserController.class})
@Import({SecurityConfig.class, JwtService.class, SandboxAccessRules.class})
@TestPropertySource(properties = "shadowbase.security.service-key=test-service-key")
class SecurityRulesTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private MetricsService metricsService;
    @MockitoBean
    private DataSourceService dataSourceService;
    @MockitoBean
    private com.shadowbase.backend.Repository.SandboxRepository sandboxRepository; // used by SandboxAccessRules

    private String adminToken;
    private String clientToken;

    @BeforeEach
    void setUp() {
        adminToken = "Bearer " + jwtService.issueToken(user(UserRole.ADMIN)).token();
        clientToken = "Bearer " + jwtService.issueToken(user(UserRole.CLIENT)).token();
        when(metricsService.getMetrics()).thenReturn(MetricsSummaryResponse.builder().replayed(5).build());
        when(metricsService.getRecentErrors(anyInt())).thenReturn(List.of());
        when(dataSourceService.listDataSources()).thenReturn(List.of());
        when(userService.listUsers()).thenReturn(List.of());
        when(userService.createUser(any())).thenReturn(UserResponse.builder().emailId("new@x.dev").role("CLIENT").build());
    }

    private static User user(UserRole role) {
        return User.builder().id(UUID.randomUUID()).emailId(role.name().toLowerCase() + "@shadowbase.dev").role(role).build();
    }

    @Test
    void pingAndLoginAreOpen() throws Exception {
        mvc.perform(get("/api/auth/ping")).andExpect(status().isOk());
        when(authService.login(any(), any()))
                .thenThrow(new org.springframework.security.authentication.BadCredentialsException("Wrong email or password."));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.c\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Wrong email or password."));
    }

    @Test
    void noTokenOrABadTokenGives401() throws Exception {
        mvc.perform(get("/api/metrics")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get("/api/metrics").header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clientCanUseTheDashboardButNotAdminPages() throws Exception {
        mvc.perform(get("/api/metrics").header("Authorization", clientToken)).andExpect(status().isOk());
        mvc.perform(get("/api/datasources").header("Authorization", clientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mvc.perform(post("/api/users").header("Authorization", clientToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailId\":\"x@y.dev\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanUseAdminPages() throws Exception {
        mvc.perform(get("/api/datasources").header("Authorization", adminToken)).andExpect(status().isOk());
        mvc.perform(post("/api/users").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailId\":\"new@x.dev\",\"password\":\"secret99\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void replayerNeedsTheRightServiceKey() throws Exception {
        String result = "{\"success\":true,\"table\":\"customers\",\"operation\":\"INSERT\"}";
        mvc.perform(post("/api/metrics/record").header(ServiceKeyAuthenticationFilter.HEADER, "test-service-key")
                        .contentType(MediaType.APPLICATION_JSON).content(result))
                .andExpect(status().is2xxSuccessful());
        mvc.perform(post("/api/metrics/record").header(ServiceKeyAuthenticationFilter.HEADER, "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON).content(result))
                .andExpect(status().isUnauthorized());
        // People can't fake replay results...
        mvc.perform(post("/api/metrics/record").header("Authorization", clientToken)
                        .contentType(MediaType.APPLICATION_JSON).content(result))
                .andExpect(status().isForbidden());
        // ...and the replayer can't open admin pages.
        mvc.perform(get("/api/datasources").header(ServiceKeyAuthenticationFilter.HEADER, "test-service-key"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header(ServiceKeyAuthenticationFilter.HEADER, "test-service-key"))
                .andExpect(status().isOk());
    }
}
