package com.procurex.controller;

import com.procurex.entity.Bid;
import com.procurex.service.BidService;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/bids")
public class BidController {
    private final BidService bidService;
    public BidController(BidService bidService) { this.bidService = bidService; }

    @PostMapping
    public ResponseEntity<BidResponse> submitBid(@Valid @RequestBody BidRequest request, Authentication authentication) {
        Bid savedBid = bidService.submitBid(
                request.tenderId(),
                request.companyName(),
                request.amount(),
                authentication.getName());
        return ResponseEntity.ok(toBidResponse(savedBid));
    }

    @GetMapping("/my")
    public ResponseEntity<List<BidResponse>> getMyBids(Authentication authentication) {
        List<BidResponse> responses = bidService.getBidsByUserEmail(authentication.getName()).stream().map(this::toBidResponse).toList();
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/tender/{tenderId}")
    public ResponseEntity<List<BidResponse>> getBidsByTender(@PathVariable Long tenderId) {
        List<BidResponse> responses = bidService.getBidsByTender(tenderId).stream().map(this::toBidResponse).toList();
        return ResponseEntity.ok(responses);
    }

    @PutMapping("/{bidId}/decision")
    public ResponseEntity<BidResponse> decideBid(@PathVariable Long bidId, @Valid @RequestBody DecisionRequest request, Authentication authentication) {
        Bid savedBid = bidService.decideBid(bidId, request.status(), authentication.getName());
        return ResponseEntity.ok(toBidResponse(savedBid));
    }

    @PutMapping("/{bidId}")
    public ResponseEntity<BidResponse> updateBid(@PathVariable Long bidId, @Valid @RequestBody BidUpdateRequest request, Authentication authentication) {
        Bid savedBid = bidService.updateBid(
                bidId,
                request.tenderId(),
                request.companyName(),
                request.amount(),
                authentication.getName());
        return ResponseEntity.ok(toBidResponse(savedBid));
    }

    @DeleteMapping("/{bidId}")
    public ResponseEntity<Void> deleteBid(@PathVariable Long bidId, Authentication authentication) {
        bidService.deleteBid(bidId, authentication.getName());
        return ResponseEntity.noContent().build();
    }

    private BidResponse toBidResponse(Bid bid) {
        return new BidResponse(bid.getId(), bid.getBidderName(), bid.getAmount(), bid.getTender().getId(), bid.getStatus().name());
    }

    public record BidRequest(
            @NotNull(message = "Tender ID is required") Long tenderId,
            @JsonAlias("bidderName")
            @NotBlank(message = "Company name is required")
            @Size(max = 150, message = "Company name must not exceed 150 characters")
            String companyName,
            @NotNull(message = "Bid amount is required") @DecimalMin(value = "0.01", message = "Bid amount must be greater than zero") BigDecimal amount
    ) {}

    public record BidUpdateRequest(
            Long tenderId,
            @JsonAlias("bidderName")
            @Size(max = 150, message = "Company name must not exceed 150 characters")
            String companyName,
            @NotNull(message = "Bid amount is required")
            @DecimalMin(value = "0.01", message = "Bid amount must be greater than zero")
            BigDecimal amount
    ) {}

    public record DecisionRequest(@NotBlank(message = "Status is required") String status) {}
    public record BidResponse(Long id, String bidderName, BigDecimal amount, Long tenderId, String status) {}
}
