package com.pixvouch.controller;

import com.pixvouch.config.JwtProperties;
import com.pixvouch.dto.ReviewImageUrls;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.GlobalExceptionHandler;
import com.pixvouch.exception.ServiceUnavailableException;
import com.pixvouch.security.CustomUserDetailsService;
import com.pixvouch.security.JwtAuthenticationFilter;
import com.pixvouch.security.JwtService;
import com.pixvouch.security.SecurityConfig;
import com.pixvouch.security.SecurityExceptionHandler;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.ReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReviewController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        SecurityExceptionHandler.class,
        GlobalExceptionHandler.class,
        Milestone5WebLayerTest.JwtTestConfig.class
})
class Milestone5WebLayerTest {

    private static final String TEST_SECRET = "pixvouch-m5-webmvc-test-jwt-secret-key-at-least-32-bytes";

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
    private JwtService jwtService;

    @MockitoBean
    private ReviewService reviewService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void createReviewFromUrl_asDeveloperAutoDimensions_returns201() throws Exception {
        String token = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        ReviewSummaryResponse created = new ReviewSummaryResponse(
                201L, 10L, "Live Hero", 1, new BigDecimal("94.10"), ReviewStatus.PENDING,
                ReviewImageUrls.forReview(201L, true), 0L, null, Instant.now()
        );
        when(reviewService.createReviewFromUrl(
                eq(10L), eq("Live Hero"), any(), eq("https://example.com"),
                isNull(), isNull(), eq(10), any(UserPrincipal.class)
        )).thenReturn(created);

        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1, 2});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews/from-url")
                        .file(design)
                        .param("screenName", "Live Hero")
                        .param("targetUrl", "https://example.com")
                        .param("colorThreshold", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(201))
                .andExpect(jsonPath("$.screenName").value("Live Hero"))
                .andExpect(jsonPath("$.matchScore").value(94.10));
    }

    @Test
    void createReviewFromUrl_asClient_returns403() throws Exception {
        String token = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews/from-url")
                        .file(design)
                        .param("screenName", "Live Hero")
                        .param("targetUrl", "https://example.com")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void createReviewFromUrl_missingTargetUrl_returns400() throws Exception {
        String token = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews/from-url")
                        .file(design)
                        .param("screenName", "Live Hero")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Required request parameter 'targetUrl' is missing"));
    }

    @Test
    void createReviewFromUrl_unsafeSsrfUrl_returns400() throws Exception {
        String token = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        when(reviewService.createReviewFromUrl(
                eq(10L), eq("Live Hero"), any(), eq("http://169.254.169.254/latest/meta-data/"),
                isNull(), isNull(), isNull(), any(UserPrincipal.class)
        )).thenThrow(new BadRequestException("Target URL resolves to a restricted or private network address"));

        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews/from-url")
                        .file(design)
                        .param("screenName", "Live Hero")
                        .param("targetUrl", "http://169.254.169.254/latest/meta-data/")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void createReviewFromUrl_whenCaptureBusy_returns503() throws Exception {
        String token = issueToken(3L, "Manager", "mgr@pixvouch.dev", Role.MANAGER);
        when(reviewService.createReviewFromUrl(
                eq(10L), eq("Live Hero"), any(), eq("https://example.com"),
                eq(1440), eq(900), isNull(), any(UserPrincipal.class)
        )).thenThrow(new ServiceUnavailableException("Another live website capture is already in progress"));

        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews/from-url")
                        .file(design)
                        .param("screenName", "Live Hero")
                        .param("targetUrl", "https://example.com")
                        .param("viewportWidth", "1440")
                        .param("viewportHeight", "900")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    private String issueToken(Long id, String name, String email, Role role) {
        User user = new User(name, email, "$2a$10$hash", role);
        user.setId(id);
        when(customUserDetailsService.loadUserByUsername(email)).thenReturn(UserPrincipal.from(user));
        return jwtService.generateToken(user);
    }
}
