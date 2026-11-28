
package com.procurex.service;

import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.entity.Bid;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Role;
import com.procurex.entity.User;
import com.procurex.exception.ResourceConflictException;
import com.procurex.exception.ResourceNotFoundException;
import com.procurex.repository.BidRepository;
import com.procurex.repository.TenderRepository;
import com.procurex.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TenderService {

    private final TenderRepository tenderRepository;
    private final BidRepository bidRepository;
    private final UserRepository userRepository;
    private final BidService bidService;

    public TenderService(TenderRepository tenderRepository, BidRepository bidRepository,
                         UserRepository userRepository, BidService bidService) {
        this.tenderRepository = tenderRepository;
        this.bidRepository = bidRepository;
        this.userRepository = userRepository;
        this.bidService = bidService;
    }

    // Create a tender
    public Tender createTender(Tender tender) {
        tender.setStatus(TenderStatus.OPEN);
        return tenderRepository.save(tender);
    }

    // Get all tenders
    public List<Tender> getAllTenders() {
        return tenderRepository.findAll();
    }

    // Get a tender by ID
    public Tender getTenderById(Long id) {
        return tenderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Tender not found with ID: " + id
                ));
    }

    // Update a tender
    @Transactional
    public Tender updateTender(Long id, Tender updatedTender) {
        Tender existingTender = getTenderForUpdate(id);

        // An expired tender is permanently closed even if an officer later edits its deadline.
        if (existingTender.getStatus() == TenderStatus.CLOSED) {
            existingTender.setStatus(TenderStatus.CLOSED);
        }

        existingTender.setTitle(updatedTender.getTitle());
        existingTender.setDescription(updatedTender.getDescription());
        existingTender.setDeadline(updatedTender.getDeadline());
        existingTender.setDepartment(updatedTender.getDepartment());
        existingTender.setEstimatedBudget(updatedTender.getEstimatedBudget());
        existingTender.setEligibilityRequirements(
                updatedTender.getEligibilityRequirements()
        );

        return tenderRepository.save(existingTender);
    }

    @Transactional
    public Tender closeTender(Long id, String officerEmail) {
        requireOfficer(officerEmail);
        Tender tender = getTenderForUpdate(id);
        if (tender.getStatus() != TenderStatus.OPEN) {
            throw new IllegalArgumentException("Only an open tender can be closed.");
        }
        tender.setStatus(TenderStatus.CLOSED);
        return tenderRepository.save(tender);
    }

    @Transactional
    public Tender awardTender(Long id, Long winningBidId, String officerEmail) {
        requireOfficer(officerEmail);
        Tender tender = getTenderForUpdate(id);
        if (tender.getStatus() != TenderStatus.CLOSED) {
            throw new IllegalArgumentException("Only a closed tender can be awarded.");
        }
        if (winningBidId == null) {
            throw new IllegalArgumentException("A winning bid is required to award a tender.");
        }

        // Lock this tender's bids in a stable order before inspecting or
        // changing any decision state.
        List<Bid> existingTenderBids = bidRepository.findByTenderIdForUpdate(id);
        Bid winner = existingTenderBids.stream()
                .filter(bid -> winningBidId.equals(bid.getId()))
                .findFirst()
                .orElse(null);

        if (winner == null) {
            if (bidRepository.findById(winningBidId).isEmpty()) {
                throw new ResourceNotFoundException(
                        "Bid not found with ID: " + winningBidId);
            }
            throw new IllegalArgumentException(
                    "The selected winning bid does not belong to this tender.");
        }
        if (winner.getStatus() != BidStatus.PENDING
                && winner.getStatus() != BidStatus.ACCEPTED) {
            throw new IllegalArgumentException(
                    "The selected winning bid must be pending or already accepted.");
        }

        if (existingTenderBids.stream().anyMatch(bid ->
                !bid.getId().equals(winner.getId())
                        && bid.getStatus() == BidStatus.ACCEPTED)) {
            throw new IllegalArgumentException(
                    "Another bid is already accepted for this tender.");
        }

        if (winner.getStatus() == BidStatus.PENDING) {
            bidService.decideBid(winner.getId(), BidStatus.ACCEPTED.name(), officerEmail);
        }
        for (Bid bid : existingTenderBids) {
            if (!bid.getId().equals(winner.getId())
                    && bid.getStatus() == BidStatus.PENDING) {
                bidService.decideBid(bid.getId(), BidStatus.REJECTED.name(), officerEmail);
            }
        }

        tender.setStatus(TenderStatus.AWARDED);
        return tenderRepository.save(tender);
    }

    private void requireOfficer(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
        if (user.getRole() != Role.OFFICER) {
            throw new AccessDeniedException("Only officers can change tender status.");
        }
    }

    private Tender getTenderForUpdate(Long id) {
        return tenderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Tender not found with ID: " + id));
    }

    // Delete a tender
    @Transactional
    public void deleteTender(Long id) {
        Tender tender = getTenderForUpdate(id);

        if (bidRepository.existsByTenderId(id)) {
            throw new ResourceConflictException(
                    "A tender with associated bids cannot be deleted.");
        }
        if (tender.getStatus() != TenderStatus.OPEN) {
            throw new ResourceConflictException(
                    "Closed or awarded tenders cannot be deleted.");
        }

        tenderRepository.delete(tender);
    }
}
