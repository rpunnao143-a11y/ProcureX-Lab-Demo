package com.procurex.security;

import com.procurex.config.SecurityConfig;
import com.procurex.controller.BidController;
import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Tender;
import com.procurex.service.BidService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BidController.class)
@Import({
        SecurityConfig.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class
})
class BidPrivacySecurityTest {

    private static final String BIDDER_A_TOKEN = "test-bidder-a-token";
    private static final String BIDDER_B_TOKEN = "test-bidder-b-token";
    private static final String OFFICER_TOKEN = "test-officer-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BidService bidService;

    @MockitoBean(name = "jwtDecoder")
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void configureTestTokens() {
        mockToken(BIDDER_A_TOKEN, "bidder-a@example.test", "ROLE_BIDDER");
        mockToken(BIDDER_B_TOKEN, "bidder-b@example.test", "ROLE_BIDDER");
        mockToken(OFFICER_TOKEN, "officer@example.test", "ROLE_OFFICER");
    }

    @Test
    void bidderAReceivesOnlyBidderAsOwnBids() throws Exception {
        when(bidService.getBidsByUserEmail("bidder-a@example.test"))
                .thenReturn(List.of(bid(81L, "Bidder A Company", "100.00")));

        mockMvc.perform(get("/api/bids/my")
                        .header("Authorization", "Bearer " + BIDDER_A_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].id").value(81))
                .andExpect(jsonPath("$[0].bidderName").value("Bidder A Company"))
                .andExpect(jsonPath("$[0].amount").value(100.00))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1]").doesNotExist());

        verify(bidService).getBidsByUserEmail("bidder-a@example.test");
    }

    @Test
    void bidderBReceivesOnlyBidderBsOwnBids() throws Exception {
        when(bidService.getBidsByUserEmail("bidder-b@example.test"))
                .thenReturn(List.of(bid(92L, "Bidder B Company", "200.00")));

        mockMvc.perform(get("/api/bids/my")
                        .header("Authorization", "Bearer " + BIDDER_B_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(92))
                .andExpect(jsonPath("$[0].bidderName").value("Bidder B Company"))
                .andExpect(jsonPath("$[0].amount").value(200.00))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1]").doesNotExist());

        verify(bidService).getBidsByUserEmail("bidder-b@example.test");
    }

    @Test
    void bidderACannotRequestBidderBsIdentityOrBids() throws Exception {
        when(bidService.getBidsByUserEmail("bidder-a@example.test"))
                .thenReturn(List.of(bid(81L, "Bidder A Company", "100.00")));

        mockMvc.perform(get("/api/bids/my")
                        .param("bidderId", "2")
                        .param("companyName", "Bidder B Company")
                        .header("Authorization", "Bearer " + BIDDER_A_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(81))
                .andExpect(jsonPath("$[?(@.bidderName == 'Bidder B Company')]").doesNotExist());

        verify(bidService).getBidsByUserEmail("bidder-a@example.test");
    }

    @Test
    void officersRetainAuthorizedAccessToTenderBids() throws Exception {
        when(bidService.getBidsByTender(7L)).thenReturn(List.of(
                bid(81L, "Bidder A Company", "100.00"),
                bid(92L, "Bidder B Company", "200.00")));

        mockMvc.perform(get("/api/bids/tender/7")
                        .header("Authorization", "Bearer " + OFFICER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(81))
                .andExpect(jsonPath("$[1].id").value(92));

        verify(bidService).getBidsByTender(7L);
    }

    @Test
    void bidderCannotAccessAllBidsForATender() throws Exception {
        mockMvc.perform(get("/api/bids/tender/7")
                        .header("Authorization", "Bearer " + BIDDER_A_TOKEN))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUsersCannotAccessBidInformation() throws Exception {
        mockMvc.perform(get("/api/bids/my"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/bids/tender/7"))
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

    private Bid bid(Long id, String companyName, String amount) {
        Bid bid = new Bid();
        ReflectionTestUtils.setField(bid, "id", id);
        Tender tender = new Tender();
        ReflectionTestUtils.setField(tender, "id", 7L);
        bid.setTender(tender);
        bid.setBidderName(companyName);
        bid.setAmount(new BigDecimal(amount));
        bid.setStatus(BidStatus.PENDING);
        return bid;
    }
}
