package com.nutritrack.controller;

import com.nutritrack.dto.Requests;
import com.nutritrack.model.FoodLog;
import com.nutritrack.service.FoodLogService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/foodlogs")
public class FoodLogController {

    private final FoodLogService foodLogService;

    public FoodLogController(FoodLogService foodLogService) {
        this.foodLogService = foodLogService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FoodLog addFood(@AuthenticationPrincipal Long userId, @RequestBody Requests.AddFood request) {
        return foodLogService.addFood(userId, request);
    }

    @GetMapping("/today")
    public List<FoodLog> today(@AuthenticationPrincipal Long userId) {
        return foodLogService.getToday(userId);
    }

    @PutMapping("/{id}")
    public FoodLog updateFood(@AuthenticationPrincipal Long userId, @PathVariable long id,
                              @RequestBody Requests.EditFood request) {
        return foodLogService.updateFood(userId, id, request);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteFood(@AuthenticationPrincipal Long userId, @PathVariable long id) {
        foodLogService.deleteFood(userId, id);
        return Map.of("success", true, "message", "Food entry deleted.");
    }
}
