package com.procurex.controller;

import com.procurex.service.OfficerDashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class OfficerDashboardController {

    private final OfficerDashboardService dashboardService;

    public OfficerDashboardController(OfficerDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/officer")
    public ResponseEntity<OfficerDashboardResponse> getOfficerDashboard() {
        return ResponseEntity.ok(dashboardService.getDashboard());
    }
}
