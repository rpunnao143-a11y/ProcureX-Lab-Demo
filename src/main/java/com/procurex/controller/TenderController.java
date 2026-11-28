
package com.procurex.controller;

import com.procurex.entity.Tender;
import com.procurex.service.TenderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tenders")
public class TenderController {

    private final TenderService tenderService;

    public TenderController(TenderService tenderService) {
        this.tenderService = tenderService;
    }

    // Create a tender
    @PostMapping
    public ResponseEntity<Tender> createTender(
            @Valid @RequestBody Tender tender) {

        Tender savedTender = tenderService.createTender(tender);
        return ResponseEntity.ok(savedTender);
    }

    // Get all tenders
    @GetMapping
    public ResponseEntity<List<Tender>> getAllTenders() {
        return ResponseEntity.ok(tenderService.getAllTenders());
    }

    // Get a tender by ID
    @GetMapping("/{id}")
    public ResponseEntity<Tender> getTenderById(
            @PathVariable Long id) {

        Tender tender = tenderService.getTenderById(id);
        return ResponseEntity.ok(tender);
    }

    // Update a tender
    @PutMapping("/{id}")
    public ResponseEntity<Tender> updateTender(
            @PathVariable Long id,
            @Valid @RequestBody Tender updatedTender) {

        Tender savedTender =
                tenderService.updateTender(id, updatedTender);

        return ResponseEntity.ok(savedTender);
    }

    // Delete a tender
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTender(
            @PathVariable Long id) {

        tenderService.deleteTender(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<Tender> closeTender(
            @PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(
                tenderService.closeTender(id, authentication.getName()));
    }

    @PostMapping("/{id}/award")
    public ResponseEntity<Tender> awardTender(
            @PathVariable Long id,
            @Valid @RequestBody AwardRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(tenderService.awardTender(
                id, request.winningBidId(), authentication.getName()));
    }

    public record AwardRequest(
            @NotNull(message = "Winning bid ID is required") Long winningBidId) {}
}
