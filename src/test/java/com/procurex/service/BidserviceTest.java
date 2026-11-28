package com.procurex.service;

import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Notification;
import com.procurex.entity.Role;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.entity.User;
import com.procurex.repository.BidRepository;
import com.procurex.repository.NotificationRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BidServiceTest {

    private static final Long BID_ID = 10L;
    private static final Long TENDER_ID = 3L;

    @Mock
    private BidRepository bidRepository;

    @Mock
    private TenderRepository tenderRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private BidService bidService;

    private User bidder;
    private User otherBidder;
    private User officer;
    private Tender openTender;
    private Bid existingBid;

    @BeforeEach
    void setUp() {
        bidder = user(1L, "Owner Personal Name", "owner@example.com", Role.BIDDER);
        otherBidder = user(2L, "Other Bidder", "other@example.com", Role.BIDDER);
        officer = user(3L, "Procurement Officer", "officer@example.com", Role.OFFICER);

        openTender = new Tender();
        ReflectionTestUtils.setField(openTender, "id", TENDER_ID);
        openTender.setTitle("Test Tender");
        openTender.setDeadline(LocalDate.now().plusDays(2));

        existingBid = new Bid();
        ReflectionTestUtils.setField(existingBid, "id", BID_ID);
        existingBid.setTender(openTender);
        existingBid.setBidder(bidder);
        existingBid.setBidderName("Original Company");
        existingBid.setAmount(new BigDecimal("450000.00"));
        existingBid.setStatus(BidStatus.PENDING);
    }

    @Test
    void bidderCannotUpdateAnotherBiddersBid() {
        stubBidMutation(otherBidder);

        assertThrows(AccessDeniedException.class, () -> bidService.updateBid(
                BID_ID, TENDER_ID, null, new BigDecimal("400000.00"), otherBidder.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void bidderCannotDeleteAnotherBiddersBid() {
        stubBidMutation(otherBidder);

        assertThrows(AccessDeniedException.class,
                () -> bidService.deleteBid(BID_ID, otherBidder.getEmail()));

        verify(bidRepository, never()).delete(any(Bid.class));
    }

    @Test
    void officerCannotUpdateBidThroughBidderWorkflow() {
        stubBidMutation(officer);

        assertThrows(AccessDeniedException.class, () -> bidService.updateBid(
                BID_ID, TENDER_ID, null, new BigDecimal("400000.00"), officer.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void officerCannotDeleteBidThroughBidderWorkflow() {
        stubBidMutation(officer);

        assertThrows(AccessDeniedException.class,
                () -> bidService.deleteBid(BID_ID, officer.getEmail()));

        verify(bidRepository, never()).delete(any(Bid.class));
    }

    @Test
    void bidCannotBeReassignedToAnotherTender() {
        stubBidMutation(bidder);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        assertThrows(IllegalArgumentException.class, () -> bidService.updateBid(
                BID_ID, 99L, null, new BigDecimal("400000.00"), bidder.getEmail()));

        assertSame(openTender, existingBid.getTender());
        verify(tenderRepository, never()).findByIdForUpdate(99L);
        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void validOwnerCanUpdatePendingBidWithoutChangingItsTender() {
        stubBidMutation(bidder);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Bid updated = bidService.updateBid(
                BID_ID,
                TENDER_ID,
                "  Updated Company  ",
                new BigDecimal("440000.00"),
                bidder.getEmail());

        assertEquals(new BigDecimal("440000.00"), updated.getAmount());
        assertEquals("Updated Company", updated.getBidderName());
        assertSame(openTender, updated.getTender());
        assertSame(bidder, updated.getBidder());
        var lockOrder = inOrder(bidRepository, tenderRepository);
        lockOrder.verify(bidRepository).findTenderIdById(BID_ID);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(bidRepository).findByIdForUpdate(BID_ID);
    }

    @Test
    void updateRequiresOriginalTenderToRemainOpen() {
        openTender.setDeadline(LocalDate.now().minusDays(1));
        stubBidMutation(bidder);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        assertThrows(IllegalArgumentException.class, () -> bidService.updateBid(
                BID_ID, TENDER_ID, null, new BigDecimal("440000.00"), bidder.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void validOwnerCanWithdrawPendingBidWhileOriginalTenderIsOpen() {
        stubBidMutation(bidder);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        bidService.deleteBid(BID_ID, bidder.getEmail());

        verify(bidRepository).delete(existingBid);
    }

    @Test
    void withdrawalRequiresOriginalTenderToRemainOpen() {
        openTender.setDeadline(LocalDate.now().minusDays(1));
        stubBidMutation(bidder);
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        assertThrows(IllegalArgumentException.class,
                () -> bidService.deleteBid(BID_ID, bidder.getEmail()));

        verify(bidRepository, never()).delete(any(Bid.class));
    }

    @Test
    void submittedCompanyNameIsPersistedSeparatelyFromPersonalName() {
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Bid saved = bidService.submitBid(
                TENDER_ID,
                "  Acme Procurement Ltd  ",
                new BigDecimal("450000.00"),
                bidder.getEmail());

        assertEquals("Acme Procurement Ltd", saved.getBidderName());
        assertEquals("Owner Personal Name", saved.getBidder().getName());
        assertSame(bidder, saved.getBidder());
        var lockOrder = inOrder(tenderRepository, bidRepository);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(bidRepository).save(any(Bid.class));
    }

    @Test
    void submittedCompanyNameMustBeNonblankAndWithinLimit() {
        assertThrows(IllegalArgumentException.class, () -> bidService.submitBid(
                TENDER_ID, "   ", new BigDecimal("450000.00"), bidder.getEmail()));
        assertThrows(IllegalArgumentException.class, () -> bidService.submitBid(
                TENDER_ID, "C".repeat(151), new BigDecimal("450000.00"), bidder.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void officerCanAcceptBidAndTriggerExistingNotifications() {
        stubBidDecision(officer);
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Bid decided = bidService.decideBid(BID_ID, "ACCEPTED", officer.getEmail());

        assertEquals(BidStatus.ACCEPTED, decided.getStatus());
        verify(notificationRepository).save(any(Notification.class));
        verify(emailService).sendBidDecisionEmail(
                bidder.getEmail(), bidder.getName(), openTender.getTitle(), "ACCEPTED");
        var lockOrder = inOrder(bidRepository, tenderRepository);
        lockOrder.verify(bidRepository).findTenderIdById(BID_ID);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(bidRepository).findByTenderIdForUpdate(TENDER_ID);
    }

    @Test
    void officerCanRejectBidAndTriggerExistingNotifications() {
        stubBidDecision(officer);
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Bid decided = bidService.decideBid(BID_ID, "REJECTED", officer.getEmail());

        assertEquals(BidStatus.REJECTED, decided.getStatus());
        verify(notificationRepository).save(any(Notification.class));
        verify(emailService).sendBidDecisionEmail(
                bidder.getEmail(), bidder.getName(), openTender.getTitle(), "REJECTED");
    }

    @Test
    void secondAcceptanceForAnotherBidIsRejectedWhenLockedReadShowsAcceptedBid() {
        Long otherBidId = 11L;
        Bid otherTenderBid = bidOwnedBy(otherBidId, otherBidder);
        when(bidRepository.findTenderIdById(BID_ID)).thenReturn(Optional.of(TENDER_ID));
        when(bidRepository.findTenderIdById(otherBidId)).thenReturn(Optional.of(TENDER_ID));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));
        when(bidRepository.findByTenderIdForUpdate(TENDER_ID))
                .thenReturn(List.of(existingBid, otherTenderBid));
        when(userRepository.findByEmail(officer.getEmail())).thenReturn(Optional.of(officer));
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Bid accepted = bidService.decideBid(BID_ID, "ACCEPTED", officer.getEmail());

        assertEquals(BidStatus.ACCEPTED, accepted.getStatus());
        assertThrows(IllegalArgumentException.class, () -> bidService.decideBid(
                otherBidId, "ACCEPTED", officer.getEmail()));
        assertEquals(1, List.of(existingBid, otherTenderBid).stream()
                .filter(bid -> bid.getStatus() == BidStatus.ACCEPTED)
                .count());
    }

    @Test
    void decisionAfterAwardIsRejectedAfterTenderAndBidLocksAreAcquired() {
        openTender.setStatus(TenderStatus.AWARDED);
        stubBidDecision(officer);

        assertThrows(IllegalArgumentException.class, () -> bidService.decideBid(
                BID_ID, BidStatus.ACCEPTED.name(), officer.getEmail()));

        var lockOrder = inOrder(bidRepository, tenderRepository);
        lockOrder.verify(bidRepository).findTenderIdById(BID_ID);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(bidRepository).findByTenderIdForUpdate(TENDER_ID);
        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void editingOrWithdrawingAfterClosureOrAwardIsRejected() {
        for (TenderStatus status : List.of(TenderStatus.CLOSED, TenderStatus.AWARDED)) {
            openTender.setStatus(status);
            stubBidMutation(bidder);

            assertThrows(IllegalArgumentException.class, () -> bidService.updateBid(
                    BID_ID, TENDER_ID, "Updated Company", new BigDecimal("440000.00"),
                    bidder.getEmail()));
            assertThrows(IllegalArgumentException.class,
                    () -> bidService.deleteBid(BID_ID, bidder.getEmail()));
        }

        verify(bidRepository, never()).save(any(Bid.class));
        verify(bidRepository, never()).delete(any(Bid.class));
    }

    @Test
    void bidderCannotSubmitAfterTenderDeadline() {
        openTender.setDeadline(LocalDate.now().minusDays(1));
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        assertThrows(IllegalArgumentException.class, () -> bidService.submitBid(
                TENDER_ID,
                "Acme Procurement Ltd",
                new BigDecimal("450000.00"),
                bidder.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void bidderCannotSubmitWhenTenderIsManuallyClosed() {
        openTender.setStatus(TenderStatus.CLOSED);
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        assertThrows(IllegalArgumentException.class, () -> bidService.submitBid(
                TENDER_ID,
                "Acme Procurement Ltd",
                new BigDecimal("450000.00"),
                bidder.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void submissionCompletedBeforeClosureIsRetainedAndLaterSubmissionIsBlocked() {
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        when(userRepository.findByEmail(officer.getEmail())).thenReturn(Optional.of(officer));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(tenderRepository.save(openTender)).thenReturn(openTender);
        TenderService tenderService = new TenderService(
                tenderRepository, bidRepository, userRepository, bidService);

        Bid submitted = bidService.submitBid(
                TENDER_ID, "Company", new BigDecimal("450000.00"), bidder.getEmail());
        tenderService.closeTender(TENDER_ID, officer.getEmail());

        assertEquals(BidStatus.PENDING, submitted.getStatus());
        assertEquals(TenderStatus.CLOSED, openTender.getStatus());
        assertThrows(IllegalArgumentException.class, () -> bidService.submitBid(
                TENDER_ID, "Later Company", new BigDecimal("440000.00"), bidder.getEmail()));

        var lockOrder = inOrder(tenderRepository, bidRepository);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(bidRepository).save(any(Bid.class));
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
        lockOrder.verify(tenderRepository).save(openTender);
        lockOrder.verify(tenderRepository).findByIdForUpdate(TENDER_ID);
    }

    @Test
    void bidderCannotSubmitWhenTenderIsAwarded() {
        openTender.setStatus(TenderStatus.AWARDED);
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));

        assertThrows(IllegalArgumentException.class, () -> bidService.submitBid(
                TENDER_ID,
                "Acme Procurement Ltd",
                new BigDecimal("450000.00"),
                bidder.getEmail()));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void bidderAReceivesOnlyBidsLinkedToTheirAuthenticatedUserId() {
        Bid bidderABid = bidOwnedBy(21L, bidder);
        Bid bidderBBid = bidOwnedBy(22L, otherBidder);
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        when(bidRepository.findOwnedBidsByBidderId(bidder.getId())).thenReturn(List.of(bidderABid));

        List<Bid> result = bidService.getBidsByUserEmail(bidder.getEmail());

        assertEquals(List.of(bidderABid), result);
        org.junit.jupiter.api.Assertions.assertFalse(result.contains(bidderBBid));
        verify(bidRepository).findOwnedBidsByBidderId(bidder.getId());
        verify(bidRepository, never()).findOwnedBidsByBidderId(otherBidder.getId());
    }

    @Test
    void tender24RahulReceivesOnlyBid117EvenIfRepositoryReturnsOtherOwnersBids() {
        Bid rachitBid87 = bidOwnedBy(87L, otherBidder);
        Bid rachitBid88 = bidOwnedBy(88L, otherBidder);
        Bid rahulBid117 = bidOwnedBy(117L, bidder);
        rachitBid87.setAmount(new BigDecimal("520000.00"));
        rachitBid88.setAmount(new BigDecimal("500000.00"));
        rachitBid88.setStatus(BidStatus.REJECTED);
        rahulBid117.setAmount(new BigDecimal("451000.00"));
        when(userRepository.findByEmail(bidder.getEmail())).thenReturn(Optional.of(bidder));
        // Simulates a broad/incorrect repository result to ensure the service remains the
        // authoritative ownership boundary before the API serializes private bid fields.
        when(bidRepository.findOwnedBidsByBidderId(bidder.getId()))
                .thenReturn(List.of(rachitBid87, rachitBid88, rahulBid117));

        List<Bid> result = bidService.getBidsByUserEmail(bidder.getEmail());

        assertEquals(List.of(rahulBid117), result);
        assertEquals(117L, result.getFirst().getId());
        assertEquals(new BigDecimal("451000.00"), result.getFirst().getAmount());
        assertEquals(BidStatus.PENDING, result.getFirst().getStatus());
        org.junit.jupiter.api.Assertions.assertFalse(result.contains(rachitBid87));
        org.junit.jupiter.api.Assertions.assertFalse(result.contains(rachitBid88));
    }

    @Test
    void bidderBReceivesOnlyBidsLinkedToTheirAuthenticatedUserId() {
        Bid bidderBBid = bidOwnedBy(22L, otherBidder);
        when(userRepository.findByEmail(otherBidder.getEmail())).thenReturn(Optional.of(otherBidder));
        when(bidRepository.findOwnedBidsByBidderId(otherBidder.getId())).thenReturn(List.of(bidderBBid));

        List<Bid> result = bidService.getBidsByUserEmail(otherBidder.getEmail());

        assertEquals(List.of(bidderBBid), result);
        verify(bidRepository).findOwnedBidsByBidderId(otherBidder.getId());
        verify(bidRepository, never()).findOwnedBidsByBidderId(bidder.getId());
    }

    @Test
    void officerCannotUsePrivateBidderBidsQuery() {
        when(userRepository.findByEmail(officer.getEmail())).thenReturn(Optional.of(officer));

        assertThrows(AccessDeniedException.class,
                () -> bidService.getBidsByUserEmail(officer.getEmail()));
        verify(bidRepository, never()).findOwnedBidsByBidderId(any());
    }

    private void stubBidAndUser(User user) {
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    private void stubBidMutation(User user) {
        stubBidAndUser(user);
        when(bidRepository.findTenderIdById(BID_ID)).thenReturn(Optional.of(TENDER_ID));
        when(bidRepository.findByIdForUpdate(BID_ID)).thenReturn(Optional.of(existingBid));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));
    }

    private void stubBidDecision(User user) {
        stubBidAndUser(user);
        when(bidRepository.findTenderIdById(BID_ID)).thenReturn(Optional.of(TENDER_ID));
        when(bidRepository.findByTenderIdForUpdate(TENDER_ID)).thenReturn(List.of(existingBid));
        when(tenderRepository.findByIdForUpdate(TENDER_ID)).thenReturn(Optional.of(openTender));
    }

    private User user(Long id, String name, String email, Role role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setName(name);
        user.setEmail(email);
        user.setRole(role);
        return user;
    }

    private Bid bidOwnedBy(Long id, User owner) {
        Bid bid = new Bid();
        ReflectionTestUtils.setField(bid, "id", id);
        bid.setBidder(owner);
        bid.setTender(openTender);
        bid.setBidderName(owner.getName() + " Company");
        bid.setAmount(new BigDecimal("400000.00"));
        bid.setStatus(BidStatus.PENDING);
        return bid;
    }
}
