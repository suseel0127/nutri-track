package com.nutritrack.service;

import com.nutritrack.dto.Responses.*;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.FoodLog;
import com.nutritrack.model.User;
import com.nutritrack.repository.FoodLogRepository;
import com.nutritrack.util.NutritionCalculator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

import static com.nutritrack.util.NutritionCalculator.round1;

/**
 * Builds everything the dashboard shows in ONE response, so the page makes one request
 * instead of one request per card.
 */
@Service
public class DashboardService {

    private final ProfileService profileService;
    private final FoodLogRepository foodLogRepository;
    private final FoodLogService foodLogService;
    private final RecommendationService recommendationService;

    public DashboardService(ProfileService profileService, FoodLogRepository foodLogRepository,
                            FoodLogService foodLogService, RecommendationService recommendationService) {
        this.profileService = profileService;
        this.foodLogRepository = foodLogRepository;
        this.foodLogService = foodLogService;
        this.recommendationService = recommendationService;
    }

    public Dashboard getDashboard(long userId) {
        User user = profileService.getUser(userId);
        if (!user.profileCompleted()) {
            throw new ApiException(HttpStatus.CONFLICT, "PROFILE_INCOMPLETE");
        }

        LocalDate today = foodLogService.today();
        // BMI, BMR, TDEE and targets were saved with the profile, so they are not recalculated here
        NutritionTotals consumed = foodLogRepository.totalsForDate(userId, today);
        List<FoodLog> todayLog = foodLogRepository.findByDate(userId, today);
        RecommendationResult recommendations = recommendationService.recommend(user, consumed, todayLog);

        return new Dashboard(user.name(), user.fitnessGoal(), user.dietaryPreference(),
                user.bmi(), NutritionCalculator.bmiCategory(user.bmi()),
                ProfileService.calorieWarning(user), today.toString(),
                progress(user.targetCalories(), consumed.calories()),
                progress(user.targetProtein(), consumed.protein()),
                progress(user.targetFat(), consumed.fat()),
                progress(user.targetCarbs(), consumed.carbohydrates()),
                todayLog, recommendations.messages(), recommendations.foods());
    }

    public RecommendationResult getRecommendations(long userId) {
        User user = profileService.getUser(userId);
        if (!user.profileCompleted()) throw new ApiException(HttpStatus.CONFLICT, "PROFILE_INCOMPLETE");
        LocalDate today = foodLogService.today();
        return recommendationService.recommend(user, foodLogRepository.totalsForDate(userId, today),
                foodLogRepository.findByDate(userId, today));
    }

    private static NutrientProgress progress(double target, double consumed) {
        return new NutrientProgress(round1(target), round1(consumed), round1(Math.max(0, target - consumed)),
                NutritionCalculator.percent(consumed, target));
    }
}
