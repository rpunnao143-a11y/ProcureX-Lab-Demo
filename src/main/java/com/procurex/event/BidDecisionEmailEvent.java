package com.procurex.event;

public record BidDecisionEmailEvent(
        String bidderEmail,
        String bidderName,
        String tenderTitle,
        String decision) {
}