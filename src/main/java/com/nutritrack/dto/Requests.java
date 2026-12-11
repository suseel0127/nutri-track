package com.nutritrack.dto;

/** JSON bodies sent by the browser. Every value is validated again in the services. */
public class Requests {

    public record Register(String name, String email, String password, String confirmPassword) {
    }

    public record Login(String email, String password) {
    }

    public record Profile(String name, Integer age, String gender, Double height, Double weight,
                          String activityLevel, String fitnessGoal, String dietaryPreference) {
    }

    /** requestId is a random id made by the browser for each Add click (stops double saving). */
    public record AddFood(Long foodId, Double quantity, String unit, String requestId) {
    }

    public record EditFood(Double quantity, String unit) {
    }

    public record ImportFood(Long fdcId) {
    }
}
