package com.pixvouch.controller;

import com.pixvouch.config.JwtProperties;
import com.pixvouch.dto.WeeklyReportMetrics;
import com.pixvouch.dto.WeeklyReportResponse;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.GlobalExceptionHandler;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.CustomUserDetailsService;
import com.pixvouch.security.JwtAuthenticationFilter;
import com.pixvouch.security.JwtService;
import com.pixvouch.security.SecurityConfig;
import com.pixvouch.security.SecurityExceptionHandler;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.FileStorageService;
import com.pixvouch.service.WeeklyReportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {WeeklyReportController.class, UserController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        SecurityExceptionHandler.class,
        GlobalExceptionHandler.class,
        Milestone3WebLayerTest.JwtTestConfig.class
})
class Milestone3WebLayerTest {

    private static final String TEST_SECRET = "pixvouch-m3-webmvc-test-jwt-secret-key-at-least-32-bytes";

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
    private WeeklyReportService weeklyReportService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void corsPreflight_fromLocalFrontendOrigin_returnsAllowedHeadersAndMethods() throws Exception {
        mockMvc.perform(options("/api/v1/projects/10/reports/weekly")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5500")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5500"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("POST")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("Authorization")));
    }

    @Test
    void listClients_asDeveloper_returnsClients_andAsClient_returns403() throws Exception {
        String devToken = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        User client = new User("Acme Client", "client@acme.com", "hash", Role.CLIENT);
        client.setId(4L);
        when(userRepository.findByRoleOrderByFullNameAsc(Role.CLIENT)).thenReturn(List.of(client));

        mockMvc.perform(get("/api/v1/users/clients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + devToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(4))
                .andExpect(jsonPath("$[0].fullName").value("Acme Client"))
                .andExpect(jsonPath("$[0].email").value("client@acme.com"));

        String clientToken = issueToken(4L, "Acme Client", "client@acme.com", Role.CLIENT);
        mockMvc.perform(get("/api/v1/users/clients")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void generateWeeklyReport_asDeveloper_returns201_andAsClient_returns403() throws Exception {
        String devToken = issueToken(1L, "Dev", "dev@pixvouch.dev", Role.DEVELOPER);
        WeeklyReportMetrics metrics = new WeeklyReportMetrics(
                2, 1, 1, 0, new BigDecimal("95.00"), 0L, 2L, 1, List.of()
        );
        WeeklyReportResponse created = new WeeklyReportResponse(
                900L, 10L, "Landing", "Acme",
                LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 27),
                "Summary", "/api/v1/reports/900/pdf", metrics, Instant.now()
        );
        when(weeklyReportService.generateWeeklyReport(eq(10L), any(), any(UserPrincipal.class)))
                .thenReturn(created);

        mockMvc.perform(post("/api/v1/projects/10/reports/weekly")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + devToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weekStart\":\"2026-12-21\",\"weekEnd\":\"2026-12-27\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(900))
                .andExpect(jsonPath("$.pdfDownloadUrl").value("/api/v1/reports/900/pdf"));

        String clientToken = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        mockMvc.perform(post("/api/v1/projects/10/reports/weekly")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void downloadReportPdf_returnsApplicationPdfWithAttachmentDisposition() throws Exception {
        String clientToken = issueToken(4L, "Client", "client@acme.com", Role.CLIENT);
        byte[] pdfBytes = "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        when(weeklyReportService.loadReportPdf(eq(900L), any(UserPrincipal.class)))
                .thenReturn(new WeeklyReportService.ReportPdfDownload(
                        new FileStorageService.LoadedPdf(new ByteArrayResource(pdfBytes), MediaType.APPLICATION_PDF),
                        "pixvouch-weekly-report-project-10-2026-12-21-to-2026-12-27.pdf"
                ));

        mockMvc.perform(get("/api/v1/reports/900/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString(".pdf")))
                .andExpect(content().bytes(pdfBytes));
    }

    private String issueToken(Long id, String name, String email, Role role) {
        User user = new User(name, email, "$2a$10$hash", role);
        user.setId(id);
        when(customUserDetailsService.loadUserByUsername(email)).thenReturn(UserPrincipal.from(user));
        return jwtService.generateToken(user);
    }
}
