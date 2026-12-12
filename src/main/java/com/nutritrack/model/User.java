package com.nutritrack.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** One row of the users table. */
public record User(
        Long id,
        String name,
        String email,
        @JsonIgnore String passwordHash,   // never sent to the browser
        Integer age,
        String gender,
        Double height,
        Double weight,
        String activityLevel,
        String fitnessGoal,
        String dietaryPreference,
        Double bmi,
        Double bmr,
        Double tdee,
        Double targetCalories,
        Double targetProtein,
        Double targetFat,
        Double targetCarbs,
        boolean profileCompleted) {
}
