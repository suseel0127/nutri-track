package com.nutritrack;

import com.nutritrack.util.NutritionCalculator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NutritionCalculatorTest {

    @Test
    void bmiExampleFromProjectDocument() {
        // 70 kg, 175 cm -> 70 / (1.75 x 1.75) = 22.86
        assertEquals(22.86, NutritionCalculator.bmi(70, 175), 0.01);
    }

    @Test
    void bmiCategories() {
        assertEquals("Underweight", NutritionCalculator.bmiCategory(18.4));
        assertEquals("Normal weight", NutritionCalculator.bmiCategory(18.5));
        assertEquals("Normal weight", NutritionCalculator.bmiCategory(24.99));
        assertEquals("Overweight", NutritionCalculator.bmiCategory(25));
        assertEquals("Overweight", NutritionCalculator.bmiCategory(29.9));
        assertEquals("Obesity range", NutritionCalculator.bmiCategory(30));
    }

    @Test
    void bmrMifflinStJeor() {
        // Male: 10x70 + 6.25x175 - 5x25 + 5 = 1673.75
        assertEquals(1673.75, NutritionCalculator.bmr("MALE", 70, 175, 25), 0.001);
        // Female: 10x60 + 6.25x160 - 5x30 - 161 = 1289
        assertEquals(1289, NutritionCalculator.bmr("FEMALE", 60, 160, 30), 0.001);
    }

    @Test
    void tdeeUsesActivityFactor() {
        assertEquals(1673.75 * 1.55, NutritionCalculator.tdee(1673.75, "MODERATELY_ACTIVE"), 0.001);
        assertEquals(1000 * 1.2, NutritionCalculator.tdee(1000, "SEDENTARY"), 0.001);
    }

    @Test
    void calorieTargetPerGoal() {
        assertEquals(2100, NutritionCalculator.calorieTarget(2500, "WEIGHT_LOSS", "MALE"), 0.001);
        assertEquals(2500, NutritionCalculator.calorieTarget(2500, "MAINTAIN", "MALE"), 0.001);
        assertEquals(2750, NutritionCalculator.calorieTarget(2500, "LEAN_BULK", "MALE"), 0.001);
        assertEquals(3000, NutritionCalculator.calorieTarget(2500, "BULK", "MALE"), 0.001);
    }

    @Test
    void calorieTargetNeverBelowSafetyMinimum() {
        // 1400 - 400 = 1000, below the 1200 kcal minimum for women
        assertEquals(1200, NutritionCalculator.calorieTarget(1400, "WEIGHT_LOSS", "FEMALE"), 0.001);
        assertEquals(1500, NutritionCalculator.calorieTarget(1700, "WEIGHT_LOSS", "MALE"), 0.001);
    }

    @Test
    void macronutrientTargets() {
        double protein = NutritionCalculator.proteinTarget(70, "WEIGHT_LOSS"); // 70 x 1.6
        assertEquals(112, protein, 0.001);
        double fat = NutritionCalculator.fatTarget(2000);                     // 2000 x 0.25 / 9
        assertEquals(55.56, fat, 0.01);
        double carbs = NutritionCalculator.carbTarget(2000, protein, fat);    // (2000 - 448 - 500) / 4
        assertEquals(263, carbs, 0.01);
    }

    @Test
    void carbTargetIsNeverNegative() {
        assertEquals(0, NutritionCalculator.carbTarget(1000, 250, 50), 0.001);
    }

    @Test
    void nutritionForQuantity() {
        // Cooked rice 130 kcal per 100 g, 200 g eaten -> 260 kcal
        assertEquals(260, NutritionCalculator.forQuantity(130, 200), 0.001);
    }

    @Test
    void percentIsSafeWithZeroTarget() {
        assertEquals(75, NutritionCalculator.percent(1800, 2400));
        assertEquals(0, NutritionCalculator.percent(100, 0));
    }
}
