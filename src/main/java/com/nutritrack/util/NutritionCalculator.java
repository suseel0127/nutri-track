package com.nutritrack.util;

import java.util.Map;

/**
 * All nutrition formulas used by NutriTrack.
 * The numbers below are the project's chosen defaults, not medical advice.
 */
public class NutritionCalculator {

    // Calories added to (or removed from) TDEE for each goal
    public static final Map<String, Double> GOAL_CALORIE_ADJUSTMENT = Map.of(
            "WEIGHT_LOSS", -400.0,
            "MAINTAIN", 0.0,
            "LEAN_BULK", 250.0,
            "BULK", 500.0);

    // Grams of protein per kg of body weight for each goal
    public static final Map<String, Double> GOAL_PROTEIN_PER_KG = Map.of(
            "WEIGHT_LOSS", 1.6,
            "MAINTAIN", 1.2,
            "LEAN_BULK", 1.8,
            "BULK", 2.0);

    public static final Map<String, Double> ACTIVITY_FACTOR = Map.of(
            "SEDENTARY", 1.2,
            "LIGHTLY_ACTIVE", 1.375,
            "MODERATELY_ACTIVE", 1.55,
            "VERY_ACTIVE", 1.725,
            "EXTRA_ACTIVE", 1.9);

    public static final double FAT_CALORIE_SHARE = 0.25;   // 25% of calories from fat
    public static final double KCAL_PER_GRAM_PROTEIN = 4;
    public static final double KCAL_PER_GRAM_CARBS = 4;
    public static final double KCAL_PER_GRAM_FAT = 9;

    // We never suggest a daily target lower than these values
    public static final double MIN_CALORIES_FEMALE = 1200;
    public static final double MIN_CALORIES_MALE = 1500;

    /** BMI = weight (kg) / (height (m) x height (m)) */
    public static double bmi(double weightKg, double heightCm) {
        double heightM = heightCm / 100.0;
        return weightKg / (heightM * heightM);
    }

    public static String bmiCategory(double bmi) {
        if (bmi < 18.5) return "Underweight";
        if (bmi < 25) return "Normal weight";
        if (bmi < 30) return "Overweight";
        return "Obesity range";
    }

    /** Mifflin-St Jeor equation. Result in kcal per day. */
    public static double bmr(String gender, double weightKg, double heightCm, int age) {
        double base = 10 * weightKg + 6.25 * heightCm - 5 * age;
        return "MALE".equals(gender) ? base + 5 : base - 161;
    }

    /** TDEE = BMR x activity factor */
    public static double tdee(double bmr, String activityLevel) {
        return bmr * ACTIVITY_FACTOR.get(activityLevel);
    }

    /** Calorie target before the safety minimum is applied. */
    public static double rawCalorieTarget(double tdee, String goal) {
        return tdee + GOAL_CALORIE_ADJUSTMENT.get(goal);
    }

    public static double minimumCalories(String gender) {
        return "MALE".equals(gender) ? MIN_CALORIES_MALE : MIN_CALORIES_FEMALE;
    }

    /** Calorie target, never below the safety minimum. */
    public static double calorieTarget(double tdee, String goal, String gender) {
        return Math.max(rawCalorieTarget(tdee, goal), minimumCalories(gender));
    }

    public static double proteinTarget(double weightKg, String goal) {
        return weightKg * GOAL_PROTEIN_PER_KG.get(goal);
    }

    public static double fatTarget(double calorieTarget) {
        return calorieTarget * FAT_CALORIE_SHARE / KCAL_PER_GRAM_FAT;
    }

    /** Carbohydrates get the calories that are left after protein and fat. Never negative. */
    public static double carbTarget(double calorieTarget, double proteinGrams, double fatGrams) {
        double remaining = calorieTarget - proteinGrams * KCAL_PER_GRAM_PROTEIN - fatGrams * KCAL_PER_GRAM_FAT;
        return Math.max(0, remaining / KCAL_PER_GRAM_CARBS);
    }

    /** Nutrient in a portion = nutrient per 100 g x grams / 100 */
    public static double forQuantity(double per100g, double grams) {
        return per100g * grams / 100.0;
    }

    /** Percentage of a target, safe when the target is zero. */
    public static int percent(double consumed, double target) {
        if (target <= 0) return 0;
        return (int) Math.round(consumed / target * 100);
    }

    public static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
