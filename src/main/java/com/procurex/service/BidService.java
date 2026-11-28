
package com.procurex.service;

import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Notification;
import com.procurex.entity.Role;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.entity.User;
import com.procurex.exception.ResourceNotFoundException;
import com.procurex.repository.BidRepository;
import com.procurex.repository.NotificationRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.repository.UserRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.mail.MailException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
public class BidService {

    private static final Logger LOGGER = LoggerFactory.getLogger(BidService.class);

    private final BidRepository bidRepository;
    private final TenderRepository tenderRepository;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final EmailService emailService;

    // Main constructor used by Spring
    @Autowired
    public BidService(
            BidRepository bidRepository,
            TenderRepository tenderRepository,
            UserRepository userRepository,
            NotificationRepository notificationRepository,
            EmailService emailService) {

        this.bidRepository = bidRepository;
        this.tenderRepository = tenderRepository;
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.emailService = emailService;
    }

    // Compatibility constructor for existing tests
    public BidService(
            BidRepository bidRepository,
            TenderRepository tenderRepository,
            UserRepository userRepository) {

        this.bidRepository = bidRepository;
        this.tenderRepository = tenderRepository;
        this.userRepository = userRepository;
        this.notificationRepository = null;
        this.emailService = null;
    }

    @Transactional
    public Bid submitBid(
            Long tenderId,
            String companyName,
            BigDecimal amount,
            String userEmail) {

        validateCompanyName(companyName);

        User bidder = getUser(userEmail);
        Tender tender = getTenderForUpdate(tenderId);

        checkTenderOpen(tender);

        if (bidder.getRole() != Role.BIDDER) {
            throw new AccessDeniedException(
                    "Only bidders can submit bids");
        }

        Bid bid = new Bid();
        bid.setTender(tender);
        bid.setBidder(bidder);
        bid.setBidderName(companyName.trim());
        bid.setAmount(amount);
        bid.setStatus(BidStatus.PENDING);

        return bidRepository.save(bid);
    }

    @Transactional(readOnly = true)
    public List<Bid> getBidsByTender(Long tenderId) {

        if (!tenderRepository.existsById(tenderId)) {
            throw new ResourceNotFoundException(
                    "Tender not found with ID: " + tenderId);
        }

        return bidRepository.findByTenderId(tenderId);
    }

    @Transactional(readOnly = true)
    public List<Bid> getBidsByUserEmail(String userEmail) {

        User bidder = getUser(userEmail);

        if (bidder.getRole() != Role.BIDDER) {
            throw new AccessDeniedException(
                    "Only bidders can view their own bids");
        }

        // Keep the ownership boundary here as well as in the repository query.
        // This prevents a malformed/broadened repository result from reaching a bidder.
        return bidRepository.findOwnedBidsByBidderId(bidder.getId()).stream()
                .filter(bid -> bid.getBidder() != null
                        && bidder.getId().equals(bid.getBidder().getId()))
                .toList();
    }

    @Transactional
    public Bid updateBid(
            Long bidId,
            Long requestedTenderId,
            String companyName,
            BigDecimal amount,
            String userEmail) {

        User currentUser = getUser(userEmail);
        Long tenderId = getBidTenderId(bidId);
        Tender originalTender = getTenderForUpdate(tenderId);
        Bid bid = getBidForUpdate(bidId);
        validateBidTender(bid, originalTender);

        checkBidOwnership(bid, currentUser);

        if (bid.getStatus() != BidStatus.PENDING) {
            throw new IllegalArgumentException(
                    "A bid with a final decision cannot be changed.");
        }

        checkTenderOpen(originalTender);

        if (requestedTenderId != null
                && !requestedTenderId.equals(originalTender.getId())) {
            throw new IllegalArgumentException(
                    "A bid cannot be reassigned to another tender.");
        }

        if (companyName != null) {
            validateCompanyName(companyName);
            bid.setBidderName(companyName.trim());
        }
        bid.setAmount(amount);

        return bidRepository.save(bid);
    }

    @Transactional
    public void deleteBid(Long bidId, String userEmail) {

        User currentUser = getUser(userEmail);
        Long tenderId = getBidTenderId(bidId);
        Tender originalTender = getTenderForUpdate(tenderId);
        Bid bid = getBidForUpdate(bidId);
        validateBidTender(bid, originalTender);

        checkBidOwnership(bid, currentUser);

        if (bid.getStatus() != BidStatus.PENDING) {
            throw new IllegalArgumentException(
                    "A bid with a final decision cannot be deleted.");
        }

        checkTenderOpen(originalTender);

        bidRepository.delete(bid);
    }

    @Transactional
    public Bid decideBid(
            Long bidId,
            String requestedStatus,
            String officerEmail) {

        User officer = getUser(officerEmail);

        if (officer.getRole() != Role.OFFICER) {
            throw new AccessDeniedException(
                    "Only officers can decide bids.");
        }

        Long tenderId = getBidTenderId(bidId);
        Tender tender = getTenderForUpdate(tenderId);
        List<Bid> tenderBids =
                bidRepository.findByTenderIdForUpdate(tenderId);
        Bid bid = tenderBids.stream()
                .filter(candidate -> bidId.equals(candidate.getId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Bid not found with ID: " + bidId));
        validateBidTender(bid, tender);

        if (tender.getStatus() == TenderStatus.AWARDED) {
            throw new IllegalArgumentException(
                    "Bid decisions are locked because this tender has been awarded.");
        }

        if (bid.getStatus() != BidStatus.PENDING) {
            throw new IllegalArgumentException(
                    "This bid already has a final decision.");
        }

        final BidStatus decision;

        try {
            decision = BidStatus.valueOf(
                    requestedStatus == null
                            ? ""
                            : requestedStatus.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Status must be ACCEPTED or REJECTED.");
        }

        if (decision == BidStatus.PENDING) {
            throw new IllegalArgumentException(
                    "An officer must choose ACCEPTED or REJECTED.");
        }

        if (decision == BidStatus.ACCEPTED
                && tenderBids.stream().anyMatch(other ->
                !other.getId().equals(bid.getId())
                        && other.getStatus() == BidStatus.ACCEPTED)) {

            throw new IllegalArgumentException(
                    "Another bid has already been accepted for this tender.");
        }

        // Save the decision
        bid.setStatus(decision);
        Bid savedBid = bidRepository.save(bid);

        String tenderTitle = savedBid.getTender().getTitle();

        // Create in-app notification for the bidder
        if (savedBid.getBidder() != null
                && notificationRepository != null) {

            Notification notification = new Notification();

            notification.setRecipient(savedBid.getBidder());
            notification.setBid(savedBid);

            notification.setType(
                    decision == BidStatus.ACCEPTED
                            ? "BID_ACCEPTED"
                            : "BID_REJECTED");

            String message;

            if (decision == BidStatus.ACCEPTED) {
                message = "Congratulations! Your bid for tender '"
                        + tenderTitle + "' has been accepted.";
            } else {
                message = "Your bid for tender '"
                        + tenderTitle + "' has been rejected.";
            }

            notification.setMessage(message);
            notification.setRead(false);

            notificationRepository.save(notification);
        }

        // Send email notification to bidder
        if (savedBid.getBidder() != null
                && emailService != null) {

            try {
                String bidderEmail =
                        savedBid.getBidder().getEmail();

                String bidderName =
                        savedBid.getBidder().getName();

                emailService.sendBidDecisionEmail(
                        bidderEmail,
                        bidderName,
                        tenderTitle,
                        decision.name()
                );

            } catch (MailException ex) {
                LOGGER.warn(
                        "Bid decision email delivery failed; the bid decision remains saved ({}).",
                        ex.getClass().getSimpleName());
            }
        }

        return savedBid;
    }

    private void checkBidOwnership(Bid bid, User currentUser) {

        if (currentUser.getRole() != Role.BIDDER) {
            throw new AccessDeniedException(
                    "Only bidder accounts can modify or withdraw bids");
        }

        boolean isOwner =
                bid.getBidder() != null
                        && bid.getBidder().getId()
                        .equals(currentUser.getId());

        if (!isOwner) {
            throw new AccessDeniedException(
                    "You are not allowed to modify this bid");
        }
    }

    private void validateCompanyName(String companyName) {
        if (companyName == null || companyName.isBlank()) {
            throw new IllegalArgumentException("Company name is required.");
        }
        if (companyName.length() > 150) {
            throw new IllegalArgumentException(
                    "Company name must not exceed 150 characters.");
        }
    }

    private Bid getBidForUpdate(Long bidId) {
        return bidRepository.findByIdForUpdate(bidId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Bid not found with ID: " + bidId));
    }

    private Long getBidTenderId(Long bidId) {
        return bidRepository.findTenderIdById(bidId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Bid not found with ID: " + bidId));
    }

    private void validateBidTender(Bid bid, Tender tender) {
        if (bid.getTender() == null
                || !tender.getId().equals(bid.getTender().getId())) {
            throw new IllegalArgumentException(
                    "The bid is no longer associated with its original tender.");
        }
    }

    private User getUser(String email) {

        return userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not found: " + email));
    }

    private Tender getTenderForUpdate(Long tenderId) {
        return tenderRepository.findByIdForUpdate(tenderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Tender not found with ID: " + tenderId));
    }

    private void checkTenderOpen(Tender tender) {

        if (tender.getStatus() != TenderStatus.OPEN) {
            throw new IllegalArgumentException(
                    "This tender is closed and no longer accepts bid changes.");
        }

        if (tender.getDeadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "This tender's deadline has passed. Bids are closed.");
        }
    }
}
