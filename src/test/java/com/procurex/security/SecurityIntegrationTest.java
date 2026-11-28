
package com.procurex.security;

import com.procurex.testsupport.IsolatedMySqlIntegrationTest;
import com.procurex.testsupport.IntegrationTestUserFixtures;
import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Notification;
import com.procurex.entity.Role;
import com.procurex.entity.Tender;
import com.procurex.entity.User;
import com.procurex.repository.BidRepository;
import com.procurex.repository.NotificationRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.repository.UserRepository;
import com.procurex.service.EmailService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyString;
import static org.junit.jupiter.api.Assertions.assertEquals;

@IsolatedMySqlIntegrationTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private BidRepository bidRepository;

    @Autowired
    private TenderRepository tenderRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @MockitoBean
    private EmailService emailService;

    private final List<Long> createdBidIds = new ArrayList<>();
    private final List<Long> createdTenderIds = new ArrayList<>();
    private final List<Long> createdNotificationIds = new ArrayList<>();

    private Tender testTender;

    @BeforeEach
    void seedTestUsersAndTender() {
        IntegrationTestUserFixtures.ensureBidder(userRepository, passwordEncoder);
        IntegrationTestUserFixtures.ensureOfficer(userRepository, passwordEncoder);
        IntegrationTestUserFixtures.ensureOtherBidder(userRepository, passwordEncoder);

        Tender tender = new Tender();
        tender.setTitle("ProcureX Integration Fixture Tender");
        tender.setDescription("Tender fixture for isolated security integration tests.");
        tender.setDeadline(LocalDate.now().plusDays(60));
        tender.setDepartment("Integration Test Department");
        tender.setEstimatedBudget(new BigDecimal("500000.00"));
        tender.setEligibilityRequirements("Integration test fixture only.");
        testTender = tenderRepository.saveAndFlush(tender);
        createdTenderIds.add(testTender.getId());
    }

    // 1. Unauthenticated requests must return 401.
    @Test
    void unauthenticatedRequestShouldReturn401() throws Exception {
        mockMvc.perform(get("/api/tenders"))
                .andExpect(status().isUnauthorized())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/tenders"));
    }

    // 2. A bidder must not be allowed to create a tender.
    @Test
    void bidderShouldNotBeAllowedToCreateTender() throws Exception {
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow(() ->
                        new AssertionError("Test bidder not found"));

        String token = jwtService.generateToken(bidder);

        mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Security Test Tender",
                                    "description": "Testing bidder permissions",
                                    "deadline": "2027-11-30",
                                    "department": "Information Technology",
                                    "estimatedBudget": 500000.00,
                                    "eligibilityRequirements": "Valid business registration required"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    // 3. An officer must be allowed to create a tender.
    @Test
    void officerShouldBeAllowedToCreateTender() throws Exception {
        User officer = userRepository
                .findByEmail(IntegrationTestUserFixtures.OFFICER_EMAIL)
                .orElseThrow(() ->
                        new AssertionError("Test officer not found"));

        if (officer.getRole() != Role.OFFICER) {
            throw new AssertionError(
                    "Test account must have OFFICER role");
        }

        String token = jwtService.generateToken(officer);

        MvcResult result = mockMvc.perform(post("/api/tenders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Officer Security Test",
                                    "description": "Testing officer permissions",
                                    "deadline": "2027-11-30",
                                    "department": "Information Technology",
                                    "estimatedBudget": 500000.00,
                                    "eligibilityRequirements": "Valid business registration required"
                                }
                                """))
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String response = result.getResponse().getContentAsString();

        long id = Long.parseLong(
                response.replaceAll(
                        "(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1"));

        createdTenderIds.add(id);
    }

    // 4. A bidder must not update another bidder's bid.
    @Test
    void bidderShouldNotUpdateAnotherBiddersBid() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        User otherBidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.OTHER_BIDDER_EMAIL)
                .orElseThrow();

        assertBothAreBidders(owner, otherBidder);

        Bid bid = createTestBid(owner, getTestTender(), "450000.00");
        String token = jwtService.generateToken(otherBidder);

        mockMvc.perform(put("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "tenderId": %d,
                                    "amount": 400000.00
                                }
                                """.formatted(testTender.getId())))
                .andExpect(status().isForbidden());
    }

    // 5. A bidder must not delete another bidder's bid.
    @Test
    void bidderShouldNotDeleteAnotherBiddersBid() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        User otherBidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.OTHER_BIDDER_EMAIL)
                .orElseThrow();

        assertBothAreBidders(owner, otherBidder);

        Bid bid = createTestBid(owner, getTestTender(), "455000.00");
        String token = jwtService.generateToken(otherBidder);

        mockMvc.perform(delete("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    // 6. A bidder must be allowed to update their own bid.
    @Test
    void bidderShouldBeAllowedToUpdateOwnBid() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        Bid bid = createTestBid(owner, getTestTender(), "450000.00");
        String token = jwtService.generateToken(owner);

        mockMvc.perform(put("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "tenderId": %d,
                                    "amount": 440000.00
                                }
                                """.formatted(testTender.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bid.getId()))
                .andExpect(jsonPath("$.amount").value(440000.00));
    }

    // 7. A bidder must be allowed to delete their own bid.
    @Test
    void bidderShouldBeAllowedToDeleteOwnBid() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        Bid bid = createTestBid(owner, getTestTender(), "455000.00");
        String token = jwtService.generateToken(owner);

        mockMvc.perform(delete("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void officerShouldNotUpdateBidThroughBidderEndpoint() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();
        User officer = userRepository
                .findByEmail(IntegrationTestUserFixtures.OFFICER_EMAIL)
                .orElseThrow();

        if (officer.getRole() != Role.OFFICER) {
            throw new AssertionError("Test account must have OFFICER role");
        }

        Bid bid = createTestBid(owner, getTestTender(), "460000.00");
        String token = jwtService.generateToken(officer);

        mockMvc.perform(put("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "tenderId": %d,
                                    "amount": 440000.00
                                }
                                """.formatted(testTender.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void officerShouldNotDeleteBidThroughBidderEndpoint() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();
        User officer = userRepository
                .findByEmail(IntegrationTestUserFixtures.OFFICER_EMAIL)
                .orElseThrow();

        if (officer.getRole() != Role.OFFICER) {
            throw new AssertionError("Test account must have OFFICER role");
        }

        Bid bid = createTestBid(owner, getTestTender(), "465000.00");
        String token = jwtService.generateToken(officer);

        mockMvc.perform(delete("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void bidderCannotReassignBidToAnotherTender() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();
        Bid bid = createTestBid(owner, getTestTender(), "470000.00");
        String token = jwtService.generateToken(owner);

        mockMvc.perform(put("/api/bids/" + bid.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "tenderId": 999999,
                                    "amount": 440000.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // 8. Requesting a nonexistent tender must return 404.
    @Test
    void requestingNonexistentTenderShouldReturn404() throws Exception {
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        String token = jwtService.generateToken(bidder);

        mockMvc.perform(get("/api/tenders/999999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }

    // 9. Updating a nonexistent bid must return 404.
    @Test
    void updatingNonexistentBidShouldReturn404() throws Exception {
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        String token = jwtService.generateToken(bidder);

        mockMvc.perform(put("/api/bids/999999")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "tenderId": %d,
                                    "amount": 440000.00
                                }
                                """.formatted(testTender.getId())))
                .andExpect(status().isNotFound())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }

    // 10. Unauthenticated user accessing tender bids must return 401.
    @Test
    void unauthenticatedAccessToTenderBidsShouldReturn401() throws Exception {
        mockMvc.perform(get("/api/bids/tender/" + testTender.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    // 11. Authenticated bidder accessing tender bids must return 403 Forbidden.
    @Test
    void bidderShouldNotAccessTenderBids() throws Exception {
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow(() ->
                        new AssertionError("Test bidder not found"));

        String token = jwtService.generateToken(bidder);

        mockMvc.perform(get("/api/bids/tender/" + testTender.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    // 12. Authorized officer can view bids for a tender.
    @Test
    void officerShouldBeAllowedToViewTenderBids() throws Exception {
        User officer = userRepository
                .findByEmail(IntegrationTestUserFixtures.OFFICER_EMAIL)
                .orElseThrow(() ->
                        new AssertionError("Test officer not found"));

        if (officer.getRole() != Role.OFFICER) {
            throw new AssertionError("Test account must have OFFICER role");
        }

        String token = jwtService.generateToken(officer);

        mockMvc.perform(get("/api/bids/tender/" + testTender.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    // 13. Bidder can access only their own bids.
    @Test
    void bidderCanAccessOnlyOwnBids() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        User otherBidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.OTHER_BIDDER_EMAIL)
                .orElseThrow();

        assertBothAreBidders(owner, otherBidder);

        Bid ownerBid = createTestBid(owner, getTestTender(), "380000.00");
        Bid otherBid = createTestBid(otherBidder, getTestTender(), "390000.00");

        String token = jwtService.generateToken(owner);

        MvcResult result = mockMvc.perform(get("/api/bids/my")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        String response = result.getResponse().getContentAsString();

        // The response must contain the owner's bid ID but must NOT contain the other bidder's bid ID
        org.junit.jupiter.api.Assertions.assertTrue(
                response.contains("\"id\":" + ownerBid.getId()),
                "Response should contain owner's bid"
        );
        org.junit.jupiter.api.Assertions.assertFalse(
                response.contains("\"id\":" + otherBid.getId()),
                "Response must NOT contain another bidder's bid"
        );
    }

    @Test
    void ownerlessLegacyBidDoesNotAppearInAnyBidderMyBidsResponse() throws Exception {
        Bid legacyBid = createOwnerlessLegacyBid("Legacy Ownerless Company");

        for (String bidderEmail : List.of(
                IntegrationTestUserFixtures.BIDDER_EMAIL,
                IntegrationTestUserFixtures.OTHER_BIDDER_EMAIL)) {
            User bidder = userRepository.findByEmail(bidderEmail).orElseThrow();
            String token = jwtService.generateToken(bidder);

            mockMvc.perform(get("/api/bids/my")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(
                            "$[?(@.id == " + legacyBid.getId() + ")]").doesNotExist());
        }
    }

    @Test
    void officerCanViewOwnerlessPendingLegacyBidForTender() throws Exception {
        Bid legacyBid = createOwnerlessLegacyBid("Officer Visible Legacy Company");
        User officer = userRepository
                .findByEmail(IntegrationTestUserFixtures.OFFICER_EMAIL)
                .orElseThrow();
        String token = jwtService.generateToken(officer);

        MvcResult result = mockMvc.perform(get("/api/bids/tender/" + testTender.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        String response = result.getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertTrue(
                response.contains("\"id\":" + legacyBid.getId()),
                "Officer response should include the ownerless legacy bid");
        org.junit.jupiter.api.Assertions.assertTrue(
                response.contains("\"bidderName\":\"Officer Visible Legacy Company\""));
        org.junit.jupiter.api.Assertions.assertTrue(
                response.contains("\"status\":\"PENDING\""));
    }

    @Test
    void officerCanDecideOwnerlessLegacyBidsWithoutNotificationsOrEmail()
            throws Exception {
        Bid acceptedLegacyBid = createOwnerlessLegacyBid("Legacy Accepted Company");
        Bid rejectedLegacyBid = createOwnerlessLegacyBid("Legacy Rejected Company");
        User officer = userRepository
                .findByEmail(IntegrationTestUserFixtures.OFFICER_EMAIL)
                .orElseThrow();
        String token = jwtService.generateToken(officer);
        Set<Long> notificationIdsBefore = notificationRepository.findAll().stream()
                .map(Notification::getId)
                .collect(java.util.stream.Collectors.toSet());

        mockMvc.perform(put("/api/bids/" + acceptedLegacyBid.getId() + "/decision")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(acceptedLegacyBid.getId()))
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        mockMvc.perform(put("/api/bids/" + rejectedLegacyBid.getId() + "/decision")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(rejectedLegacyBid.getId()))
                .andExpect(jsonPath("$.status").value("REJECTED"));

        assertEquals(BidStatus.ACCEPTED,
                bidRepository.findById(acceptedLegacyBid.getId()).orElseThrow().getStatus());
        assertEquals(BidStatus.REJECTED,
                bidRepository.findById(rejectedLegacyBid.getId()).orElseThrow().getStatus());
        Set<Long> notificationIdsAfter = notificationRepository.findAll().stream()
                .map(Notification::getId)
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(notificationIdsBefore, notificationIdsAfter,
                "Ownerless bid decisions must not create notifications.");
        verify(emailService, never()).sendBidDecisionEmail(
                anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void bidderCannotAccessOfficerTenderBidsWhenLegacyBidIsOwnerless() throws Exception {
        createOwnerlessLegacyBid("Private Officer Legacy Company");
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();
        String token = jwtService.generateToken(bidder);

        mockMvc.perform(get("/api/bids/tender/" + testTender.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    // 14. Requesting a nonexistent notification must return 404.
    @Test
    void requestingNonexistentNotificationShouldReturn404() throws Exception {
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        String token = jwtService.generateToken(bidder);

        mockMvc.perform(put("/api/notifications/999999/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    // 15. A user must not mark another user's notification as read (403).
    @Test
    void unauthorizedNotificationAccessShouldReturn403() throws Exception {
        User owner = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow();

        User otherBidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.OTHER_BIDDER_EMAIL)
                .orElseThrow();

        Notification notification = new Notification();
        notification.setRecipient(owner);
        notification.setType("TEST");
        notification.setMessage("Test notification for owner");
        notification.setRead(false);

        Notification saved = notificationRepository.saveAndFlush(notification);
        createdNotificationIds.add(saved.getId());

        String otherToken = jwtService.generateToken(otherBidder);

        mockMvc.perform(put("/api/notifications/" + saved.getId() + "/read")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden())
                .andExpect(content()
                        .contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    // 16. CORS preflight OPTIONS request for allowed Vite origin must succeed.
    @Test
    void corsPreflightForViteFrontendShouldReturnAllowedOrigin() throws Exception {
        mockMvc.perform(options("/api/tenders")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    // Helper: retrieve the existing test tender.
    private Tender getTestTender() {
        if (testTender == null || testTender.getId() == null) {
            throw new AssertionError("Test tender fixture was not initialized");
        }
        return testTender;
    }

    // Helper: create a bid and track it for cleanup.
    private Bid createTestBid(
            User owner, Tender tender, String amount) {

        Bid bid = new Bid();
        bid.setTender(tender);
        bid.setBidder(owner);
        bid.setBidderName(owner.getName());
        bid.setAmount(new BigDecimal(amount));

        Bid savedBid = bidRepository.saveAndFlush(bid);
        createdBidIds.add(savedBid.getId());

        return savedBid;
    }

    private Bid createOwnerlessLegacyBid(String companyName) {
        Bid bid = new Bid();
        bid.setTender(getTestTender());
        bid.setBidder(null);
        bid.setBidderName(companyName);
        bid.setAmount(new BigDecimal("375000.00"));
        bid.setStatus(BidStatus.PENDING);

        Bid savedBid = bidRepository.saveAndFlush(bid);
        createdBidIds.add(savedBid.getId());
        return savedBid;
    }

    private void assertBothAreBidders(
            User owner, User otherBidder) {

        if (owner.getRole() != Role.BIDDER
                || otherBidder.getRole() != Role.BIDDER) {
            throw new AssertionError(
                    "Both accounts must have BIDDER role");
        }
    }

    // Clean up only records created by these tests.
    @AfterEach
    void cleanUpTestData() {
        for (Long notifId : createdNotificationIds) {
            if (notificationRepository.existsById(notifId)) {
                notificationRepository.deleteById(notifId);
            }
        }
        createdNotificationIds.clear();

        for (Long bidId : createdBidIds) {
            if (bidRepository.existsById(bidId)) {
                bidRepository.deleteById(bidId);
            }
        }
        createdBidIds.clear();

        for (Long tenderId : createdTenderIds) {
            if (tenderRepository.existsById(tenderId)) {
                tenderRepository.deleteById(tenderId);
            }
        }
        createdTenderIds.clear();
    }
}
