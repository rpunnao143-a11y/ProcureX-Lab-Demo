package com.procurex.controller;

import java.time.LocalDate;
import java.util.List;

public record OfficerDashboardResponse(
        long totalTenders,
        long openTenders,
        long closedTenders,
        long awardedTenders,
        long totalBids,
        long pendingBids,
        long acceptedBids,
        long rejectedBids,
        List<TenderRecord> recentTenderActivity,
        List<TenderRecord> upcomingDeadlines) {

    public record TenderRecord(
            Long id,
            String title,
            String department,
            String status,
            LocalDate deadline) {}
}
