package com.procurex.service;

import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Role;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.entity.User;
import com.procurex.exception.ResourceNotFoundException;
import com.procurex.repository.BidRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenderServiceTest {

    private static final long TENDER_ID = 7L;
    private static final String OFFICER_EMAIL = "officer@example.test";
    private static final String BIDDER_EMAIL = "bidder@example.test";

    @Mock private TenderRepository tenderRepository;
    @Mock private BidRepository bidRepository;
    @Mock private UserRepository userRepository;
    @Mock private BidService bidService;

    private TenderService tenderService;
    private Tender tender;
    private User officer;
    private User bidder;
    private Bid winner;
    private Bid otherBid;

    @BeforeEach
    void setUp() {
        tenderService = new TenderService(
                tenderRepository, bidRepository, userRepository, bidService);
        tender = new Tender();
        ReflectionTestUtils.setField(tender, "id", TENDER_ID);
        tender.setTitle("Test tender");
        tender.setDeadline(LocalDate.now().plusDays(3));
        tender.setStatus(TenderStatus.OPEN);

        officer = user(1L, OFFICER_EMAIL, Role.OFFICER);
        bidder = user(2L, BIDDER_EMAIL, Role.BIDDER);

        winner = bid(11L, tender, BidStatus.PENDING);
        otherBid = bid(12L, tender, BidStatus.PENDING);
    }

    @Test
    void newTenderIsAlwaysOpen() {
        tender.setStatus(TenderStatus.AWARDED);
        when(tenderRepository.save(tender)).thenReturn(tender);

        Tender created = tenderService.createTender(tender);

        assertEquals(TenderStatus.OPEN, created.getStatus());
    }

    @Test
    void expiredTenderIsReportedAsClosed() {
        tender.setDeadline(LocalDate.now().minusDays(1));

        assertEquals(TenderStatus.CLOSED, tender.getStatus());
    }

    @Test
    void officerCanCloseOpenTender() {
        givenOfficer();
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(tenderRepository.save(tender)).thenReturn(tender);

        Tender closed = tenderService.closeTender(TENDER_ID, OFFICER_EMAIL);

        assertEquals(TenderStatus.CLOSED, closed.getStatus());
        verify(tenderRepository).findByIdForUpdate(TENDER_ID);
    }

    @Test
    void tenderUpdateUsesParentWriteLock() {
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(tenderRepository.save(tender)).thenReturn(tender);
        Tender updated = new Tender();
        updated.setTitle("Updated tender");
        updated.setDescription("Updated description");
        updated.setDeadline(LocalDate.now().plusDays(5));
        updated.setDepartment("Updated department");
        updated.setEligibilityRequirements("Updated requirements");

        Tender result = tenderService.updateTender(TENDER_ID, updated);

        assertEquals("Updated tender", result.getTitle());
        verify(tenderRepository).findByIdForUpdate(TENDER_ID);
    }

    @Test
    void tenderDeleteUsesParentWriteLock() {
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));

        tenderService.deleteTender(TENDER_ID);

        verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        verify(tenderRepository).delete(tender);
    }

    @Test
    void bidderCannotCloseOrAwardTender() {
        when(userRepository.findByEmail(BIDDER_EMAIL)).thenReturn(Optional.of(bidder));

        assertThrows(AccessDeniedException.class,
                () -> tenderService.closeTender(TENDER_ID, BIDDER_EMAIL));
        assertThrows(AccessDeniedException.class,
                () -> tenderService.awardTender(TENDER_ID, 11L, BIDDER_EMAIL));
        verify(tenderRepository, never()).save(any(Tender.class));
    }

    @Test
    void cannotCloseTenderThatIsNotOpen() {
        givenOfficer();
        tender.setStatus(TenderStatus.CLOSED);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));

        assertThrows(IllegalArgumentException.class,
                () -> tenderService.closeTender(TENDER_ID, OFFICER_EMAIL));
        verify(tenderRepository, never()).save(any(Tender.class));
    }

    @Test
    void cannotAwardOpenTender() {
        givenOfficer();
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));

        assertThrows(IllegalArgumentException.class,
                () -> tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL));
        verify(bidRepository, never()).findById(11L);
    }

    @Test
    void winningBidMustBelongToTender() {
        givenOfficer();
        tender.setStatus(TenderStatus.CLOSED);
        Tender otherTender = new Tender();
        ReflectionTestUtils.setField(otherTender, "id", 99L);
        Bid foreignBid = bid(11L, otherTender, BidStatus.PENDING);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(bidRepository.findByTenderIdForUpdate(TENDER_ID)).thenReturn(List.of());
        when(bidRepository.findById(11L)).thenReturn(Optional.of(foreignBid));

        assertThrows(IllegalArgumentException.class,
                () -> tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL));
        verify(bidService, never()).decideBid(any(), any(), any());
    }

    @Test
    void officerAwardsValidBidAndRejectsOtherPendingBids() {
        givenOfficer();
        tender.setStatus(TenderStatus.CLOSED);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(bidRepository.findByTenderIdForUpdate(TENDER_ID)).thenReturn(List.of(winner, otherBid));
        when(tenderRepository.save(tender)).thenReturn(tender);

        Tender awarded = tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL);

        assertEquals(TenderStatus.AWARDED, awarded.getStatus());
        verify(bidService).decideBid(11L, BidStatus.ACCEPTED.name(), OFFICER_EMAIL);
        verify(bidService).decideBid(12L, BidStatus.REJECTED.name(), OFFICER_EMAIL);
        var lockOrder = inOrder(tenderRepository, bidRepository);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(bidRepository).findByTenderIdForUpdate(TENDER_ID);
    }

    @Test
    void repeatedAwardAfterTheFirstAwardIsRejected() {
        givenOfficer();
        tender.setStatus(TenderStatus.CLOSED);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(bidRepository.findByTenderIdForUpdate(TENDER_ID)).thenReturn(List.of(winner, otherBid));
        when(tenderRepository.save(tender)).thenReturn(tender);

        Tender awarded = tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL);

        assertEquals(TenderStatus.AWARDED, awarded.getStatus());
        assertThrows(IllegalArgumentException.class,
                () -> tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL));
        verify(bidService).decideBid(11L, BidStatus.ACCEPTED.name(), OFFICER_EMAIL);
    }

    @Test
    void awardIsRejectedWhenAnotherDecisionHasAlreadyAcceptedABid() {
        givenOfficer();
        tender.setStatus(TenderStatus.CLOSED);
        otherBid.setStatus(BidStatus.ACCEPTED);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(bidRepository.findByTenderIdForUpdate(TENDER_ID)).thenReturn(List.of(winner, otherBid));

        assertThrows(IllegalArgumentException.class,
                () -> tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL));
        verify(tenderRepository, never()).save(any(Tender.class));
        verify(bidService, never()).decideBid(any(), any(), any());
    }

    @Test
    void awardedTenderMustHaveAWinningBid() {
        givenOfficer();
        tender.setStatus(TenderStatus.CLOSED);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(tender));
        when(bidRepository.findById(11L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> tenderService.awardTender(TENDER_ID, 11L, OFFICER_EMAIL));
        verify(tenderRepository, never()).save(any(Tender.class));
    }

    private void givenOfficer() {
        when(userRepository.findByEmail(OFFICER_EMAIL)).thenReturn(Optional.of(officer));
    }

    private User user(Long id, String email, Role role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setRole(role);
        return user;
    }

    private Bid bid(Long id, Tender bidTender, BidStatus status) {
        Bid bid = new Bid();
        ReflectionTestUtils.setField(bid, "id", id);
        bid.setTender(bidTender);
        bid.setStatus(status);
        return bid;
    }
}
