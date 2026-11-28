package com.procurex.service;

import com.procurex.controller.OfficerDashboardResponse;
import com.procurex.entity.BidStatus;
import com.procurex.entity.Tender;
import com.procurex.entity.TenderStatus;
import com.procurex.repository.BidRepository;
import com.procurex.repository.TenderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class OfficerDashboardService {

    private static final int ACTIVITY_LIMIT = 5;

    private final TenderRepository tenderRepository;
    private final BidRepository bidRepository;

    public OfficerDashboardService(
            TenderRepository tenderRepository,
            BidRepository bidRepository) {
        this.tenderRepository = tenderRepository;
        this.bidRepository = bidRepository;
    }

    @Transactional(readOnly = true)
    public OfficerDashboardResponse getDashboard() {
        List<Tender> tenders = tenderRepository.findAll();
        Map<TenderStatus, Long> tenderCounts = new EnumMap<>(TenderStatus.class);
        for (TenderStatus status : TenderStatus.values()) {
            tenderCounts.put(status, 0L);
        }
        tenders.forEach(tender -> tenderCounts.merge(tender.getStatus(), 1L, Long::sum));

        Map<BidStatus, Long> bidCounts = new EnumMap<>(BidStatus.class);
        long totalBids = 0;
        for (BidRepository.BidStatusCount statusCount : bidRepository.countAllBidsByStatus()) {
            long count = statusCount.getTotalCount() == null ? 0 : statusCount.getTotalCount();
            bidCounts.put(statusCount.getStatus(), count);
            totalBids += count;
        }

        Comparator<Tender> byIdDescending = Comparator
                .comparing(Tender::getId, Comparator.nullsLast(Comparator.reverseOrder()));
        List<OfficerDashboardResponse.TenderRecord> recentActivity = tenders.stream()
                .sorted(byIdDescending)
                .limit(ACTIVITY_LIMIT)
                .map(this::toTenderRecord)
                .toList();

        LocalDate today = LocalDate.now();
        List<OfficerDashboardResponse.TenderRecord> upcomingDeadlines = tenders.stream()
                .filter(tender -> tender.getStatus() == TenderStatus.OPEN)
                .filter(tender -> tender.getDeadline() != null
                        && !tender.getDeadline().isBefore(today))
                .sorted(Comparator.comparing(Tender::getDeadline))
                .limit(ACTIVITY_LIMIT)
                .map(this::toTenderRecord)
                .toList();

        return new OfficerDashboardResponse(
                tenders.size(),
                tenderCounts.get(TenderStatus.OPEN),
                tenderCounts.get(TenderStatus.CLOSED),
                tenderCounts.get(TenderStatus.AWARDED),
                totalBids,
                bidCounts.getOrDefault(BidStatus.PENDING, 0L),
                bidCounts.getOrDefault(BidStatus.ACCEPTED, 0L),
                bidCounts.getOrDefault(BidStatus.REJECTED, 0L),
                recentActivity,
                upcomingDeadlines);
    }

    private OfficerDashboardResponse.TenderRecord toTenderRecord(Tender tender) {
        return new OfficerDashboardResponse.TenderRecord(
                tender.getId(), tender.getTitle(), tender.getDepartment(),
                tender.getStatus().name(), tender.getDeadline());
    }
}
