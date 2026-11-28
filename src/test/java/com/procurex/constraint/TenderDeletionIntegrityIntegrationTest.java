package com.procurex.constraint;

import com.procurex.controller.TenderController;
import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Role;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.entity.User;
import com.procurex.exception.GlobalExceptionHandler;
import com.procurex.repository.BidRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.security.JwtService;
import com.procurex.service.TenderService;
import com.procurex.testsupport.IsolatedConstraintMySqlTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Verifies tender deletion safeguards against the isolated MySQL test schema. */
@IsolatedConstraintMySqlTest
class TenderDeletionIntegrityIntegrationTest {

    @Autowired
    private TenderService tenderService;

    @Autowired
    private TenderRepository tenderRepository;

    @Autowired
    private BidRepository bidRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private SecurityFilterChain securityFilterChain;

    @Autowired
    private GlobalExceptionHandler globalExceptionHandler;

    private final List<Long> fixtureTenderIds = new ArrayList<>();
    private final List<Long> fixtureBidIds = new ArrayList<>();

    @Test
    void refusesToDeleteTenderWithPendingBid() throws Exception {
        Tender tender = createTender(TenderStatus.OPEN);
        Bid bid = createBid(tender, BidStatus.PENDING);

        deleteAsOfficer(tender.getId()).andExpect(status().isConflict());

        assertTenderAndBidRemain(tender, bid);
    }

    @Test
    void refusesToDeleteTenderWithAcceptedBid() throws Exception {
        Tender tender = createTender(TenderStatus.OPEN);
        Bid bid = createBid(tender, BidStatus.ACCEPTED);

        deleteAsOfficer(tender.getId()).andExpect(status().isConflict());

        assertTenderAndBidRemain(tender, bid);
    }

    @Test
    void refusesToDeleteTenderWithRejectedBid() throws Exception {
        Tender tender = createTender(TenderStatus.OPEN);
        Bid bid = createBid(tender, BidStatus.REJECTED);

        deleteAsOfficer(tender.getId()).andExpect(status().isConflict());

        assertTenderAndBidRemain(tender, bid);
    }

    @Test
    void refusesToDeleteClosedTenderWithoutBids() throws Exception {
        Tender tender = createTender(TenderStatus.CLOSED);

        deleteAsOfficer(tender.getId()).andExpect(status().isConflict());

        assertTrue(tenderRepository.existsById(tender.getId()));
    }

    @Test
    void refusesToDeleteAwardedTenderWithoutBids() throws Exception {
        Tender tender = createTender(TenderStatus.AWARDED);

        deleteAsOfficer(tender.getId()).andExpect(status().isConflict());

        assertTrue(tenderRepository.existsById(tender.getId()));
    }

    @Test
    void failedDeletionLeavesTenderAndAllBidsUnchanged() throws Exception {
        Tender tender = createTender(TenderStatus.OPEN);
        Bid pending = createBid(tender, BidStatus.PENDING);
        Bid accepted = createBid(tender, BidStatus.ACCEPTED);
        Bid rejected = createBid(tender, BidStatus.REJECTED);

        deleteAsOfficer(tender.getId()).andExpect(status().isConflict());

        assertTrue(tenderRepository.existsById(tender.getId()));
        assertEquals(BidStatus.PENDING, findBid(pending.getId()).getStatus());
        assertEquals(BidStatus.ACCEPTED, findBid(accepted.getId()).getStatus());
        assertEquals(BidStatus.REJECTED, findBid(rejected.getId()).getStatus());
        assertEquals(3, bidRepository.findByTenderId(tender.getId()).size());
    }

    @Test
    void bidderReceivesForbiddenWhenDeletingTender() throws Exception {
        Tender tender = createTender(TenderStatus.OPEN);

        mockMvc().perform(delete("/api/tenders/{id}", tender.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(Role.BIDDER)))
                .andExpect(status().isForbidden());

        assertTrue(tenderRepository.existsById(tender.getId()));
    }

    @Test
    void integrityViolationsContinueMappingToConflict() {
        var response = globalExceptionHandler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("synthetic test violation"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
    }

    @Test
    void openTenderWithoutBidsCanStillBeDeleted() throws Exception {
        Tender tender = createTender(TenderStatus.OPEN);

        deleteAsOfficer(tender.getId()).andExpect(status().isNoContent());

        assertFalse(tenderRepository.existsById(tender.getId()));
    }

    @AfterEach
    void removeOnlyFixturesCreatedByThisTest() {
        for (Long bidId : fixtureBidIds) {
            if (bidRepository.existsById(bidId)) {
                bidRepository.deleteById(bidId);
            }
        }
        for (Long tenderId : fixtureTenderIds) {
            if (tenderRepository.existsById(tenderId)) {
                tenderRepository.deleteById(tenderId);
            }
        }
        fixtureBidIds.clear();
        fixtureTenderIds.clear();
    }

    private Tender createTender(TenderStatus status) {
        Tender tender = new Tender();
        tender.setTitle("Tender deletion fixture " + System.nanoTime());
        tender.setDescription("Created only for isolated deletion integration tests.");
        tender.setDeadline(LocalDate.now().plusDays(30));
        tender.setDepartment("DB-3 tests");
        tender.setEstimatedBudget(new BigDecimal("100000.00"));
        tender.setEligibilityRequirements("Isolated test fixture.");
        tender.setStatus(status);

        Tender savedTender = tenderRepository.saveAndFlush(tender);
        fixtureTenderIds.add(savedTender.getId());
        return savedTender;
    }

    private Bid createBid(Tender tender, BidStatus status) {
        Bid bid = new Bid();
        bid.setTender(tender);
        bid.setBidderName("DB-3 test company");
        bid.setAmount(new BigDecimal("50000.00"));
        bid.setStatus(status);

        Bid savedBid = bidRepository.saveAndFlush(bid);
        fixtureBidIds.add(savedBid.getId());
        return savedBid;
    }

    private void assertTenderAndBidRemain(Tender tender, Bid bid) {
        assertTrue(tenderRepository.existsById(tender.getId()));
        assertNotNull(findBid(bid.getId()));
        assertEquals(bid.getStatus(), findBid(bid.getId()).getStatus());
    }

    private Bid findBid(Long bidId) {
        return bidRepository.findById(bidId).orElseThrow();
    }

    private org.springframework.test.web.servlet.ResultActions deleteAsOfficer(Long tenderId)
            throws Exception {
        return mockMvc().perform(delete("/api/tenders/{id}", tenderId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken(Role.OFFICER)));
    }

    private String bearerToken(Role role) {
        User principal = new User();
        principal.setEmail("db3-" + role.name().toLowerCase() + "@procurex.test");
        principal.setRole(role);
        return "Bearer " + jwtService.generateToken(principal);
    }

    private MockMvc mockMvc() {
        return MockMvcBuilders.standaloneSetup(new TenderController(tenderService))
                .setControllerAdvice(globalExceptionHandler)
                .addFilters(new FilterChainProxy(List.of(securityFilterChain)))
                .build();
    }
}
