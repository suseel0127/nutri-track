package com.nutritrack.dto;

import com.nutritrack.model.Food;
import com.nutritrack.model.FoodLog;
import com.nutritrack.model.FoodServing;

import java.util.List;

/** JSON objects sent back to the browser. */
public class Responses {

    public record Profile(String name, String email, Integer age, String gender, Double height, Double weight,
                          String activityLevel, String fitnessGoal, String dietaryPreference,
                          Double bmi, String bmiCategory, Double bmr, Double tdee,
                          Double targetCalories, Double targetProtein, Double targetFat, Double targetCarbs,
                          boolean profileCompleted, String warning) {
    }

    public record FoodSearchItem(Long id, String foodName, String category, String preparationType,
                                 double calories, double protein, double fat, double carbohydrates,
                                 String dataQuality, String alsoKnownAs) {
    }

    public record SearchResult(List<FoodSearchItem> results, String correctedQuery, int page, boolean hasMore) {
    }

    public record FoodDetail(Food food, List<FoodServing> servings, List<String> aliases, String qualityNote) {
    }

    /** A food found in the USDA online database. Values are per 100 g. */
    public record OnlineFood(long fdcId, String description, String dataType, String category,
                             double calories, double protein, double fat, double carbohydrates, Long localFoodId) {

        public OnlineFood withLocalFoodId(Long id) {
            return new OnlineFood(fdcId, description, dataType, category, calories, protein, fat, carbohydrates, id);
        }
    }

    public record OnlineFoodDetail(OnlineFood food, List<FoodServing> servings) {
    }

    public record OnlineSearchResult(List<OnlineFood> results, String message) {
    }

    public record NutritionTotals(double calories, double protein, double fat, double carbohydrates) {
    }

    public record NutrientProgress(double target, double consumed, double remaining, int percent) {
    }

    public record Recommendation(Long foodId, String foodName, double quantity, String unit, String quantityText,
                                 double grams, double calories, double protein, double fat, double carbohydrates,
                                 String reason, String dataQuality) {
    }

    public record RecommendationResult(List<String> messages, List<Recommendation> foods) {
    }

    public record Dashboard(String name, String fitnessGoal, String dietaryPreference, double bmi, String bmiCategory,
                            String calorieWarning, String date,
                            NutrientProgress calories, NutrientProgress protein, NutrientProgress fat,
                            NutrientProgress carbohydrates,
                            List<FoodLog> todayLog, List<String> messages, List<Recommendation> recommendations) {
    }
}
