package com.nutritrack.controller;

import com.nutritrack.dto.Requests;
import com.nutritrack.dto.Responses;
import com.nutritrack.service.FoodImportService;
import com.nutritrack.service.FoodSearchService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/foods")
public class FoodController {

    private final FoodSearchService foodSearchService;
    private final FoodImportService foodImportService;

    public FoodController(FoodSearchService foodSearchService, FoodImportService foodImportService) {
        this.foodSearchService = foodSearchService;
        this.foodImportService = foodImportService;
    }

    /** Local search. Autocomplete uses size=10, the full result list uses size=20 with pages. */
    @GetMapping("/search")
    public Responses.SearchResult search(@RequestParam String q,
                                         @RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int size) {
        return foodSearchService.search(q, page, size);
    }

    /** Search the USDA online database. */
    @GetMapping("/online")
    public Responses.OnlineSearchResult searchOnline(@RequestParam String q, @AuthenticationPrincipal Long userId) {
        return foodSearchService.searchOnline(q, userId);
    }

    @GetMapping("/{id}")
    public Responses.FoodDetail getFood(@PathVariable long id) {
        return foodSearchService.getFood(id);
    }

    /** Save a food chosen from the online results. Only the USDA id is accepted, never nutrition values. */
    @PostMapping("/import")
    public Responses.FoodDetail importFood(@RequestBody Requests.ImportFood request, @AuthenticationPrincipal Long userId) {
        return foodImportService.importFood(request.fdcId(), userId);
    }
}
