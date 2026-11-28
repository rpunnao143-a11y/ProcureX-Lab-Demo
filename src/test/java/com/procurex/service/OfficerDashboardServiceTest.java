package com.procurex.service;

import com.procurex.controller.OfficerDashboardResponse;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.repository.BidRepository;
import com.procurex.repository.TenderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OfficerDashboardServiceTest {

    @Mock
    private TenderRepository tenderRepository;

    @Mock
    private BidRepository bidRepository;

    @InjectMocks
    private OfficerDashboardService dashboardService;

    @Test
    void calculatesStatusTotalsAndReturnsRecentAndUpcomingTenderRecords() {
        Tender futureOpen = tender(1L, TenderStatus.OPEN, LocalDate.now().plusDays(5));
        Tender expired = tender(2L, TenderStatus.OPEN, LocalDate.now().minusDays(1));
        Tender manuallyClosed = tender(3L, TenderStatus.CLOSED, LocalDate.now().plusDays(10));
        Tender awarded = tender(4L, TenderStatus.AWARDED, LocalDate.now().plusDays(20));

        when(tenderRepository.findAll()).thenReturn(
                List.of(futureOpen, expired, manuallyClosed, awarded));
        when(bidRepository.countAllBidsByStatus()).thenReturn(List.of(
                count(BidStatus.PENDING, 2L),
                count(BidStatus.ACCEPTED, 1L),
                count(BidStatus.REJECTED, 3L)));

        OfficerDashboardResponse result = dashboardService.getDashboard();

        assertEquals(4, result.totalTenders());
        assertEquals(1, result.openTenders());
        assertEquals(2, result.closedTenders());
        assertEquals(1, result.awardedTenders());
        assertEquals(6, result.totalBids());
        assertEquals(2, result.pendingBids());
        assertEquals(1, result.acceptedBids());
        assertEquals(3, result.rejectedBids());
        assertEquals(List.of(4L, 3L, 2L, 1L), result.recentTenderActivity().stream()
                .map(OfficerDashboardResponse.TenderRecord::id).toList());
        assertEquals(List.of(1L), result.upcomingDeadlines().stream()
                .map(OfficerDashboardResponse.TenderRecord::id).toList());
    }

    @Test
    void emptyDatabaseReturnsZeroCountsAndEmptyLists() {
        when(tenderRepository.findAll()).thenReturn(List.of());
        when(bidRepository.countAllBidsByStatus()).thenReturn(List.of());

        OfficerDashboardResponse result = dashboardService.getDashboard();

        assertEquals(0, result.totalTenders());
        assertEquals(0, result.totalBids());
        assertEquals(0, result.pendingBids());
        assertEquals(0, result.acceptedBids());
        assertEquals(0, result.rejectedBids());
        assertEquals(List.of(), result.recentTenderActivity());
        assertEquals(List.of(), result.upcomingDeadlines());
    }

    private Tender tender(Long id, TenderStatus status, LocalDate deadline) {
        Tender tender = new Tender();
        ReflectionTestUtils.setField(tender, "id", id);
        tender.setTitle("Tender " + id);
        tender.setDepartment("Department " + id);
        tender.setDeadline(deadline);
        tender.setStatus(status);
        return tender;
    }

    private BidRepository.BidStatusCount count(BidStatus status, Long totalCount) {
        return new BidRepository.BidStatusCount() {
            @Override
            public BidStatus getStatus() {
                return status;
            }

            @Override
            public Long getTotalCount() {
                return totalCount;
            }
        };
    }
}
