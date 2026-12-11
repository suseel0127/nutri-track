package com.nutritrack.controller;

import com.nutritrack.dto.Responses;
import com.nutritrack.service.DashboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public Responses.Dashboard dashboard(@AuthenticationPrincipal Long userId) {
        return dashboardService.getDashboard(userId);
    }

    @GetMapping("/recommendations")
    public Responses.RecommendationResult recommendations(@AuthenticationPrincipal Long userId) {
        return dashboardService.getRecommendations(userId);
    }
}
