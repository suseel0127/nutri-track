package com.nutritrack.service;

import com.nutritrack.dto.Responses.FoodDetail;
import com.nutritrack.dto.Responses.OnlineFood;
import com.nutritrack.dto.Responses.OnlineFoodDetail;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.Food;
import com.nutritrack.repository.FoodRepository;
import com.nutritrack.util.SearchNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Automatic database expansion:
 * when a user picks a food from the online results, it is checked and saved permanently,
 * so every user finds it locally next time without calling the API again.
 */
@Service
public class FoodImportService {

    private static final Logger log = LoggerFactory.getLogger(FoodImportService.class);
    public static final String SOURCE_USDA = "USDA_FDC";

    private static final String[] PREPARATION_WORDS = {"raw", "boiled", "steamed", "fried", "roasted", "baked",
            "grilled", "broiled", "stewed", "braised", "cooked", "dried", "canned", "frozen"};

    private final FoodRepository foodRepository;
    private final ExternalFoodApiService externalApi;
    private final CacheService cacheService;
    private final RateLimitService rateLimitService;
    private final FoodSearchService foodSearchService;

    public FoodImportService(FoodRepository foodRepository, ExternalFoodApiService externalApi,
                             CacheService cacheService, RateLimitService rateLimitService,
                             FoodSearchService foodSearchService) {
        this.foodRepository = foodRepository;
        this.externalApi = externalApi;
        this.cacheService = cacheService;
        this.rateLimitService = rateLimitService;
        this.foodSearchService = foodSearchService;
    }

    public FoodDetail importFood(Long fdcId, long userId) {
        if (fdcId == null || fdcId <= 0) throw ApiException.badRequest("Invalid food id.");
        String externalId = String.valueOf(fdcId);

        // 1. Already saved? Then no API call is needed
        Optional<Food> existing = foodRepository.findBySourceAndExternalId(SOURCE_USDA, externalId);
        if (existing.isPresent()) return foodSearchService.getFood(existing.get().id());

        // 2. Get the real values from USDA (never from the browser).
        //    Identical imports at the same moment share one API call.
        //    No database transaction is open while we wait for the API.
        OnlineFoodDetail detail = cacheService.runOnce("food:" + fdcId, () -> {
            rateLimitService.checkExternalRequest(userId);
            return externalApi.getFood(fdcId);
        }, 15);
        if (detail == null) throw ApiException.notFound("This food was not found in the online database.");

        OnlineFood online = detail.food();
        validate(online);

        String normalizedName = SearchNormalizer.normalize(online.description());
        // 3. The same food may already exist under the same name with the same calories
        Optional<Food> similar = foodRepository.findSimilarByName(normalizedName, online.calories());
        if (similar.isPresent()) return foodSearchService.getFood(similar.get().id());

        // 4. Save (the database UNIQUE constraint stops duplicates from simultaneous imports)
        Food food = new Food(null, truncate(online.description(), 200),
                online.category().isBlank() ? "Imported from USDA" : truncate(online.category(), 100),
                preparationFromName(online.description()),
                "UNKNOWN", // we do not guess veg / non-veg for imported foods
                online.calories(), online.protein(), online.fat(), online.carbohydrates(),
                SOURCE_USDA, externalId, "EXTERNAL_API", 0);
        long foodId = foodRepository.saveImportedFood(food, normalizedName, detail.servings());
        foodSearchService.addToVocabulary(normalizedName);
        log.info("Imported USDA food {} into the local database", fdcId);
        return foodSearchService.getFood(foodId);
    }

    /** Values per 100 g must be realistic before they go into the shared database. */
    static void validate(OnlineFood f) {
        boolean valid = f.calories() >= 0 && f.calories() <= 900
                && f.protein() >= 0 && f.protein() <= 100
                && f.fat() >= 0 && f.fat() <= 100
                && f.carbohydrates() >= 0 && f.carbohydrates() <= 100
                && f.protein() + f.fat() + f.carbohydrates() <= 105;
        if (!valid) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The nutrition data for this food looks incorrect, so it was not saved.");
        }
    }

    static String preparationFromName(String name) {
        Set<String> words = new HashSet<>(Arrays.asList(SearchNormalizer.normalize(name).split(" ")));
        for (String p : PREPARATION_WORDS) {
            if (words.contains(p)) return Character.toUpperCase(p.charAt(0)) + p.substring(1);
        }
        return "Not specified";
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
