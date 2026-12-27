package com.pixvouch.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixvouch.config.JwtProperties;
import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.CreatePinRequest;
import com.pixvouch.dto.FeedbackPinResponse;
import com.pixvouch.dto.ReviewImageUrls;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.ConflictException;
import com.pixvouch.exception.GlobalExceptionHandler;
import com.pixvouch.security.CustomUserDetailsService;
import com.pixvouch.security.JwtAuthenticationFilter;
import com.pixvouch.security.JwtService;
import com.pixvouch.security.SecurityConfig;
import com.pixvouch.security.SecurityExceptionHandler;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.ApprovalService;
import com.pixvouch.service.FileStorageService;
import com.pixvouch.service.PinService;
import com.pixvouch.service.ReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ReviewController.class, PinController.class, ApprovalController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        SecurityExceptionHandler.class,
        GlobalExceptionHandler.class,
        Milestone2WebLayerTest.JwtTestConfig.class
})
class Milestone2WebLayerTest {

    private static final String TEST_SECRET = "pixvouch-m2-webmvc-test-jwt-secret-key-at-least-32-bytes";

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
    private ReviewService reviewService;

    @MockitoBean
    private PinService pinService;

    @MockitoBean
    private ApprovalService approvalService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void createReview_asDeveloperMultipart_returns201() throws Exception {
        String token = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        ReviewSummaryResponse created = new ReviewSummaryResponse(
                100L, 10L, "Checkout", 1, new BigDecimal("97.50"), ReviewStatus.PENDING,
                ReviewImageUrls.forReview(100L, true), 0L, null, Instant.now()
        );
        when(reviewService.createReview(eq(10L), eq("Checkout"), any(), any(), eq(10), any(UserPrincipal.class)))
                .thenReturn(created);

        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1, 2});
        MockMultipartFile build = new MockMultipartFile("buildImage", "build.png", "image/png", new byte[]{3, 4});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews")
                        .file(design)
                        .file(build)
                        .param("screenName", "Checkout")
                        .param("colorThreshold", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.matchScore").value(97.50));
    }

    @Test
    void createReview_asClient_returns403() throws Exception {
        String token = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        MockMultipartFile design = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});
        MockMultipartFile build = new MockMultipartFile("buildImage", "build.png", "image/png", new byte[]{2});

        mockMvc.perform(multipart("/api/v1/projects/10/reviews")
                        .file(design)
                        .file(build)
                        .param("screenName", "Checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void streamReviewImage_returnsPngWithPrivateCacheControlHeader() throws Exception {
        String token = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        byte[] pngPayload = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
        when(reviewService.loadReviewImage(eq(100L), eq("diff"), any(UserPrincipal.class)))
                .thenReturn(new FileStorageService.LoadedImage(new ByteArrayResource(pngPayload), MediaType.IMAGE_PNG));

        mockMvc.perform(get("/api/v1/reviews/100/images/diff")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, max-age=3600"))
                .andExpect(content().bytes(pngPayload));
    }

    @Test
    void createPin_outOfRangeCoordinates_returns400WithFieldErrors() throws Exception {
        String token = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        CreatePinRequest invalid = new CreatePinRequest(new BigDecimal("101.00"), new BigDecimal("-1.00"), "   ");

        mockMvc.perform(post("/api/v1/reviews/100/pins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.posX").exists())
                .andExpect(jsonPath("$.fieldErrors.posY").exists())
                .andExpect(jsonPath("$.fieldErrors.commentText").exists());
    }

    @Test
    void createPin_onApprovedReview_returns409Conflict() throws Exception {
        String token = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        CreatePinRequest valid = new CreatePinRequest(new BigDecimal("50.00"), new BigDecimal("50.00"), "Check border");
        when(pinService.createPin(eq(100L), any(), any(UserPrincipal.class)))
                .thenThrow(new ConflictException("Cannot add feedback pins to an already APPROVED review"));

        mockMvc.perform(post("/api/v1/reviews/100/pins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void resolvePin_asClient_returns403_andAsDeveloper_returns200() throws Exception {
        String clientToken = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        mockMvc.perform(patch("/api/v1/pins/500/resolve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isForbidden());

        String devToken = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        FeedbackPinResponse resolved = new FeedbackPinResponse(
                500L, 100L, 4L, "Client", new BigDecimal("10.00"), new BigDecimal("20.00"),
                "Fix spacing", PinStatus.RESOLVED, Instant.now(), Instant.now()
        );
        when(pinService.resolvePin(eq(500L), any(UserPrincipal.class))).thenReturn(resolved);

        mockMvc.perform(patch("/api/v1/pins/500/resolve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + devToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));
    }

    @Test
    void approveReview_asDeveloper_returns403_andAsClientWithoutBody_returns201() throws Exception {
        String devToken = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        mockMvc.perform(post("/api/v1/reviews/100/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + devToken))
                .andExpect(status().isForbidden());

        String clientToken = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        ApprovalResponse approval = new ApprovalResponse(700L, 100L, 4L, "Client", null, Instant.now());
        when(approvalService.approveReview(eq(100L), any(), any(UserPrincipal.class))).thenReturn(approval);

        mockMvc.perform(post("/api/v1/reviews/100/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(700))
                .andExpect(jsonPath("$.reviewId").value(100));
    }

    private String issueToken(Long id, String name, String email, Role role) {
        User user = new User(name, email, "$2a$10$hash", role);
        user.setId(id);
        when(customUserDetailsService.loadUserByUsername(email)).thenReturn(UserPrincipal.from(user));
        return jwtService.generateToken(user);
    }
}
