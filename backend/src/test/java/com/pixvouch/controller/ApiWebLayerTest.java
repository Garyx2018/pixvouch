package com.pixvouch.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixvouch.config.JwtProperties;
import com.pixvouch.dto.AuthResponse;
import com.pixvouch.dto.CreateProjectRequest;
import com.pixvouch.dto.ProjectResponse;
import com.pixvouch.dto.RegisterRequest;
import com.pixvouch.entity.ProjectStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.DuplicateEmailException;
import com.pixvouch.exception.GlobalExceptionHandler;
import com.pixvouch.security.CustomUserDetailsService;
import com.pixvouch.security.JwtAuthenticationFilter;
import com.pixvouch.security.JwtService;
import com.pixvouch.security.SecurityConfig;
import com.pixvouch.security.SecurityExceptionHandler;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.AuthService;
import com.pixvouch.service.ProjectService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, ProjectController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        SecurityExceptionHandler.class,
        GlobalExceptionHandler.class,
        ApiWebLayerTest.JwtTestConfig.class
})
class ApiWebLayerTest {

    private static final String TEST_SECRET = "pixvouch-webmvc-test-jwt-secret-key-at-least-32-bytes";

    @TestConfiguration
    static class JwtTestConfig {
        @Bean
        JwtService jwtService() {
            return new JwtService(new JwtProperties(TEST_SECRET, 3600000L));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private ProjectService projectService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void register_invalidPayload_returns400WithFieldErrors() throws Exception {
        RegisterRequest invalid = new RegisterRequest("", "not-an-email", "short", null);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.fieldErrors.fullName").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andExpect(jsonPath("$.fieldErrors.role").exists());
    }

    @Test
    void register_duplicateEmail_returns409ConsistentError() throws Exception {
        RegisterRequest request = new RegisterRequest("Dev One", "dev@pixvouch.dev", "StrongPass123", Role.DEVELOPER);
        when(authService.register(any())).thenThrow(new DuplicateEmailException("Email is already registered: dev@pixvouch.dev"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Email is already registered: dev@pixvouch.dev"))
                .andExpect(jsonPath("$.fieldErrors").isMap());
    }

    @Test
    void register_validPayload_returns201() throws Exception {
        RegisterRequest request = new RegisterRequest("Dev One", "dev@pixvouch.dev", "StrongPass123", Role.DEVELOPER);
        AuthResponse response = new AuthResponse("jwt", "Bearer", 3600000L, 1L, "Dev One", "dev@pixvouch.dev", Role.DEVELOPER);
        when(authService.register(any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value("jwt"))
                .andExpect(jsonPath("$.role").value("DEVELOPER"));
    }

    @Test
    void listProjects_withoutJwt_returns401ConsistentError() throws Exception {
        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.fieldErrors").isMap());
    }

    @Test
    void createProject_asClientJwt_returns403ConsistentError() throws Exception {
        User client = new User("Client One", "client@acme.com", "$2a$10$hash", Role.CLIENT);
        client.setId(4L);
        String token = jwtService.generateToken(client);
        when(customUserDetailsService.loadUserByUsername("client@acme.com")).thenReturn(UserPrincipal.from(client));

        CreateProjectRequest request = new CreateProjectRequest("Redesign", "Acme", null);

        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.fieldErrors").isMap());
    }

    @Test
    void listProjects_withValidDeveloperJwt_returns200() throws Exception {
        User dev = new User("Dev One", "dev@pixvouch.dev", "$2a$10$hash", Role.DEVELOPER);
        dev.setId(1L);
        String token = jwtService.generateToken(dev);
        when(customUserDetailsService.loadUserByUsername("dev@pixvouch.dev")).thenReturn(UserPrincipal.from(dev));

        ProjectResponse project = new ProjectResponse(
                10L, "Landing Page", "Acme", 1L, "Dev One", null, null, ProjectStatus.ACTIVE, Instant.now()
        );
        when(projectService.listProjects(any(UserPrincipal.class))).thenReturn(List.of(project));

        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(10))
                .andExpect(jsonPath("$[0].name").value("Landing Page"))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }
}
