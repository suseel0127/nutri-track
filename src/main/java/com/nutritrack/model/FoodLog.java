package com.nutritrack.model;

import java.time.LocalDate;

/** One food eaten by a user. The nutrition values are a saved copy (snapshot). */
public record FoodLog(
        Long id,
        Long foodId,
        String foodName,
        double quantity,
        String measurementUnit,
        double quantityGrams,
        double calories,
        double protein,
        double fat,
        double carbohydrates,
        LocalDate logDate) {
}
