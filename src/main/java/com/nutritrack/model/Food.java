package com.nutritrack.model;

/** One row of the foods table. Nutrition values are per 100 grams. */
public record Food(
        Long id,
        String foodName,
        String category,
        String preparationType,
        String dietaryClassification,
        double calories,
        double protein,
        double fat,
        double carbohydrates,
        String source,
        String externalId,
        String dataQuality,
        int usageCount) {
}
