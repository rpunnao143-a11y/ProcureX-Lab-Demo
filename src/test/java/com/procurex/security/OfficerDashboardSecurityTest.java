package com.procurex.security;

import com.procurex.config.SecurityConfig;
import com.procurex.controller.OfficerDashboardController;
import com.procurex.controller.OfficerDashboardResponse;
import com.procurex.service.OfficerDashboardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OfficerDashboardController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class OfficerDashboardSecurityTest {

    private static final String OFFICER_TOKEN = "dashboard-officer-test-token";
    private static final String BIDDER_TOKEN = "dashboard-bidder-test-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OfficerDashboardService dashboardService;

    @MockitoBean(name = "jwtDecoder")
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void configureTestTokens() {
        mockToken(OFFICER_TOKEN, "officer@example.test", "ROLE_OFFICER");
        mockToken(BIDDER_TOKEN, "bidder@example.test", "ROLE_BIDDER");
    }

    @Test
    void officerCanReadAggregateDashboard() throws Exception {
        when(dashboardService.getDashboard()).thenReturn(new OfficerDashboardResponse(
                3, 1, 1, 1, 5, 2, 1, 2, List.of(), List.of()));

        mockMvc.perform(get("/api/dashboard/officer")
                        .header("Authorization", "Bearer " + OFFICER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalTenders").value(3))
                .andExpect(jsonPath("$.totalBids").value(5));

        verify(dashboardService).getDashboard();
    }

    @Test
    void bidderCannotReadOfficerAggregateDashboard() throws Exception {
        mockMvc.perform(get("/api/dashboard/officer")
                        .header("Authorization", "Bearer " + BIDDER_TOKEN))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserCannotReadOfficerAggregateDashboard() throws Exception {
        mockMvc.perform(get("/api/dashboard/officer"))
                .andExpect(status().isUnauthorized());
    }

    private void mockToken(String token, String email, String role) {
        Instant issuedAt = Instant.now();
        Jwt jwt = Jwt.withTokenValue(token)
                .header("alg", "HS512")
                .claim("sub", email)
                .claim("role", role)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plusSeconds(300))
                .build();
        when(jwtDecoder.decode(token)).thenReturn(jwt);
    }
}
