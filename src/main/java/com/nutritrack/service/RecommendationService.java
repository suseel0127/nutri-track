package com.nutritrack.service;

import com.nutritrack.dto.Responses.NutritionTotals;
import com.nutritrack.dto.Responses.Recommendation;
import com.nutritrack.dto.Responses.RecommendationResult;
import com.nutritrack.model.Food;
import com.nutritrack.model.FoodLog;
import com.nutritrack.model.FoodServing;
import com.nutritrack.model.User;
import com.nutritrack.repository.FoodRepository;
import com.nutritrack.util.NutritionCalculator;
import org.springframework.stereotype.Service;

import java.util.*;

import static com.nutritrack.util.NutritionCalculator.forQuantity;
import static com.nutritrack.util.NutritionCalculator.round1;

/**
 * Rule-based recommendation engine ("AI" here means rules and scoring, not machine learning).
 *
 * Steps:
 *  1. Work out what is still remaining today (calories, protein, fat, carbohydrates).
 *  2. Load ready-to-eat foods from the database that match the user's dietary preference.
 *  3. For each food, calculate a practical meal-sized portion (at most 450 kcal, 250 g or 4 pieces).
 *  4. Give each food a score: how well the portion fills its share of the remaining needs,
 *     plus a bonus for protein efficiency (protein per 100 kcal) and popularity.
 *  5. Return the best 5 different foods with a short reason.
 */
@Service
public class RecommendationService {

    public static final int MAX_RECOMMENDATIONS = 5;
    private static final double MIN_REMAINING_CALORIES = 80;
    private static final double MAX_PORTION_GRAMS = 250;
    private static final double MAX_PORTION_CALORIES = 450;
    private static final double MAX_PORTION_PROTEIN = 30;
    private static final long MAX_PIECES = 4;

    /** Which food classes each dietary preference may eat. */
    static final Map<String, List<String>> ALLOWED_FOOD_CLASSES = Map.of(
            "VEGAN", List.of("VEGAN"),
            "VEGETARIAN", List.of("VEGAN", "VEGETARIAN"),
            "EGGETARIAN", List.of("VEGAN", "VEGETARIAN", "EGG"),
            "NON_VEGETARIAN", List.of("VEGAN", "VEGETARIAN", "EGG", "NON_VEG"));

    private static final Map<String, String> PROTEIN_EXAMPLES = Map.of(
            "VEGAN", "dal, chickpeas, soya chunks or tofu",
            "VEGETARIAN", "paneer, curd, dal or chickpeas",
            "EGGETARIAN", "eggs, paneer, curd or dal",
            "NON_VEGETARIAN", "eggs, chicken, fish or dal");

    private final FoodRepository foodRepository;

    public RecommendationService(FoodRepository foodRepository) {
        this.foodRepository = foodRepository;
    }

    public RecommendationResult recommend(User user, NutritionTotals consumed, List<FoodLog> todayLog) {
        double remCal = Math.max(0, user.targetCalories() - consumed.calories());
        double remProtein = Math.max(0, user.targetProtein() - consumed.protein());
        double remFat = Math.max(0, user.targetFat() - consumed.fat());
        double remCarbs = Math.max(0, user.targetCarbs() - consumed.carbohydrates());

        List<String> messages = analyse(user, consumed, todayLog, remCal, remProtein);
        if (remCal < MIN_REMAINING_CALORIES) return new RecommendationResult(messages, List.of());

        // How big each gap is compared with its daily target (0 = no gap, 1 = nothing eaten yet)
        double proteinGap = gapRatio(remProtein, user.targetProtein());
        double carbGap = gapRatio(remCarbs, user.targetCarbs());
        double fatGap = gapRatio(remFat, user.targetFat());
        boolean focusProtein = proteinGap >= carbGap && remProtein >= 5;

        List<String> allowed = ALLOWED_FOOD_CLASSES.getOrDefault(user.dietaryPreference(), List.of("VEGAN"));
        Map<Long, FoodServing> pieceSizes = foodRepository.findPieceServingsOfRecommendable();
        List<ScoredFood> scored = new ArrayList<>();
        for (Food food : foodRepository.findRecommendable(allowed)) {
            ScoredFood s = scoreFood(food, pieceSizes.get(food.id()), remCal, remProtein, remFat, remCarbs,
                    proteinGap, carbGap, fatGap, focusProtein);
            if (s != null) scored.add(s);
        }
        scored.sort((a, b) -> Double.compare(b.score, a.score));

        // Pick the best foods, but not two foods that start with the same word (e.g. two "chicken" dishes)
        List<Recommendation> picks = new ArrayList<>();
        Set<String> usedFirstWords = new HashSet<>();
        for (ScoredFood s : scored) {
            String firstWord = s.recommendation.foodName().toLowerCase().split("[ ,(]")[0];
            if (!usedFirstWords.add(firstWord)) continue;
            picks.add(s.recommendation);
            if (picks.size() == MAX_RECOMMENDATIONS) break;
        }
        return new RecommendationResult(messages, picks);
    }

    private record ScoredFood(Recommendation recommendation, double score) {
    }

    private ScoredFood scoreFood(Food food, FoodServing piece, double remCal, double remProtein, double remFat, double remCarbs,
                                 double proteinGap, double carbGap, double fatGap, boolean focusProtein) {
        // One suggestion is one meal-sized portion: at most MAX_PORTION_CALORIES (or what is left today)
        double portionCalories = Math.min(remCal, Math.max(150, Math.min(remCal * 0.4, MAX_PORTION_CALORIES)));
        double maxGrams = Math.min(MAX_PORTION_GRAMS, portionCalories / food.calories() * 100);

        // What this one portion should ideally give: the same share of every remaining need
        double share = portionCalories / remCal;
        double portionProtein = Math.min(remProtein * share * 2, MAX_PORTION_PROTEIN); // protein gets extra weight
        double portionCarbs = remCarbs * share;
        double portionFat = remFat * share;

        // Portion size: enough to give the protein goal, or a calorie-based portion
        double grams = (focusProtein && food.protein() > 0)
                ? portionProtein / food.protein() * 100
                : maxGrams;
        grams = Math.min(grams, maxGrams);

        double minGrams = food.calories() > 400 ? 10 : 30; // nuts are eaten in small amounts
        if (grams < minGrams) return null;

        // Use whole pieces when the food has a piece size (e.g. 2 idli, 1 boiled egg)
        double quantity;
        String unit;
        String quantityText;
        if (piece != null) {
            double pieceGrams = piece.gramsPerUnit();
            long maxPieces = Math.min(MAX_PIECES, (long) Math.floor(maxGrams / pieceGrams));
            if (maxPieces < 1) return null;
            quantity = Math.max(1, Math.min(maxPieces, Math.round(grams / pieceGrams)));
            grams = quantity * pieceGrams;
            unit = "piece";
            quantityText = (long) quantity + " x " + piece.servingDescription().replaceFirst("^1 ", "");
        } else {
            grams = Math.max(minGrams, Math.round(grams / 5) * 5.0);
            quantity = grams;
            unit = FoodLogService.GRAMS;
            quantityText = (long) grams + " g";
        }

        double cal = forQuantity(food.calories(), grams);
        double protein = forQuantity(food.protein(), grams);
        double fat = forQuantity(food.fat(), grams);
        double carbs = forQuantity(food.carbohydrates(), grams);
        if (cal > remCal) return null; // never suggest more than what is left today

        // How well this portion matches the portion goals (each gap weighted by its size)
        double weightSum = proteinGap + carbGap + fatGap;
        double coverage = weightSum == 0 ? 0 :
                (proteinGap * cover(protein, portionProtein) + carbGap * cover(carbs, portionCarbs)
                        + fatGap * cover(fat, portionFat)) / weightSum;

        // Protein efficiency = grams of protein per 100 kcal (safe: calories > 0 is checked in SQL)
        double proteinPer100Kcal = food.protein() / food.calories() * 100;
        double efficiencyBonus = proteinGap * Math.min(proteinPer100Kcal / 10, 1) * 0.3;
        double popularityBonus = Math.log10(1 + food.usageCount()) * 0.05;
        // Too much fat or carbs for this portion lowers the score
        double penalty = (fat > Math.max(portionFat * 1.5, 5) ? 0.2 : 0)
                + (carbs > Math.max(portionCarbs * 1.5, 10) ? 0.1 : 0);
        double qualityFactor = "RECIPE_ESTIMATE".equals(food.dataQuality()) ? 0.97 : 1.0;

        double score = (coverage + efficiencyBonus + popularityBonus - penalty) * qualityFactor;

        String reason;
        if (focusProtein && protein >= 8) {
            reason = "Good protein source: about " + Math.round(protein) + " g protein for " + Math.round(cal) + " kcal.";
        } else if (carbs >= 15) {
            reason = "Gives energy from carbohydrates: about " + Math.round(carbs) + " g carbs for " + Math.round(cal) + " kcal.";
        } else {
            reason = "Light option that fits within your remaining " + Math.round(remCal) + " kcal.";
        }

        Recommendation rec = new Recommendation(food.id(), food.foodName(), quantity, unit, quantityText,
                round1(grams), round1(cal), round1(protein), round1(fat), round1(carbs), reason, food.dataQuality());
        return new ScoredFood(rec, score);
    }

    private static double gapRatio(double remaining, double target) {
        if (target <= 0) return 0;
        return Math.min(1, remaining / target);
    }

    private static double cover(double provided, double remaining) {
        if (remaining <= 0) return 0;
        return Math.min(provided / remaining, 1);
    }

    /** Simple nutrition analysis messages shown on the dashboard. */
    private List<String> analyse(User user, NutritionTotals consumed, List<FoodLog> todayLog,
                                 double remCal, double remProtein) {
        List<String> messages = new ArrayList<>();
        double target = user.targetCalories();
        int caloriePercent = NutritionCalculator.percent(consumed.calories(), target);
        int proteinPercent = NutritionCalculator.percent(consumed.protein(), user.targetProtein());

        if (todayLog.isEmpty()) {
            messages.add("No food logged yet today. Use Add Food to start tracking.");
            return messages;
        }

        if (consumed.calories() > target) {
            messages.add("Calorie target exceeded by about " + Math.round(consumed.calories() - target)
                    + " kcal. That is okay once in a while. There is no need to skip meals or exercise extra.");
            if ("WEIGHT_LOSS".equals(user.fitnessGoal())) {
                FoodLog biggest = Collections.max(todayLog, Comparator.comparingDouble(FoodLog::calories));
                if (biggest.quantityGrams() > 50) {
                    double saved = biggest.calories() / biggest.quantityGrams() * 50;
                    messages.add("Tip for future meals: a 50 g smaller portion of " + biggest.foodName()
                            + " saves about " + Math.round(saved) + " kcal.");
                }
            }
        } else {
            messages.add("You have about " + Math.round(remCal) + " kcal remaining for today.");
        }

        if (remProtein >= 5) {
            messages.add("You need about " + Math.round(remProtein) + " g more protein today. Good sources for you: "
                    + PROTEIN_EXAMPLES.getOrDefault(user.dietaryPreference(), "dal or chickpeas") + ".");
            if (caloriePercent >= 75 && proteinPercent < 50) {
                messages.add("Protein intake is low compared with the calories eaten so far.");
            }
        } else {
            messages.add("Protein target reached for today.");
        }

        if (caloriePercent >= 90 && caloriePercent <= 110 && proteinPercent >= 90) {
            messages.add("Good progress! You are close to all of today's main targets.");
        } else if (caloriePercent < 50 && consumed.calories() > 0) {
            messages.add("You can increase healthy food portions later in the day if you are hungry.");
        }
        return messages;
    }
}
