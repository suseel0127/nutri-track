package com.nutritrack.model;

/** A measurement unit for a food, for example 1 piece of idli = 40 g. */
public record FoodServing(
        String unitName,
        String servingDescription,
        double gramsPerUnit,
        String source,
        boolean estimate) {
}
