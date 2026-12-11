package com.nutritrack.service;

import com.nutritrack.dto.Requests;
import com.nutritrack.dto.Responses;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.User;
import com.nutritrack.repository.UserRepository;
import com.nutritrack.util.NutritionCalculator;
import org.springframework.stereotype.Service;

import java.util.Set;

import static com.nutritrack.util.NutritionCalculator.round1;

@Service
public class ProfileService {

    public static final Set<String> GENDERS = Set.of("MALE", "FEMALE");
    public static final Set<String> DIETS = Set.of("VEGETARIAN", "NON_VEGETARIAN", "EGGETARIAN", "VEGAN");

    private final UserRepository userRepository;

    public ProfileService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User getUser(long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Please log in again."));
    }

    public Responses.Profile getProfile(long userId) {
        return toResponse(getUser(userId));
    }

    /**
     * Saves the profile and recalculates BMI, BMR, TDEE and all daily targets.
     * They are stored, so the dashboard does not recalculate them on every visit.
     */
    public Responses.Profile updateProfile(long userId, Requests.Profile p) {
        String name = AuthService.validateName(p.name());
        if (p.age() == null || p.age() < 18 || p.age() > 80) {
            throw ApiException.badRequest("Age must be between 18 and 80 years. NutriTrack is designed for adults.");
        }
        if (p.gender() == null || !GENDERS.contains(p.gender())) throw ApiException.badRequest("Please select male or female.");
        if (p.height() == null || p.height() < 120 || p.height() > 230) {
            throw ApiException.badRequest("Height must be between 120 and 230 cm.");
        }
        if (p.weight() == null || p.weight() < 30 || p.weight() > 250) {
            throw ApiException.badRequest("Weight must be between 30 and 250 kg.");
        }
        if (p.activityLevel() == null || !NutritionCalculator.ACTIVITY_FACTOR.containsKey(p.activityLevel())) {
            throw ApiException.badRequest("Please select an activity level.");
        }
        if (p.fitnessGoal() == null || !NutritionCalculator.GOAL_CALORIE_ADJUSTMENT.containsKey(p.fitnessGoal())) {
            throw ApiException.badRequest("Please select a fitness goal.");
        }
        if (p.dietaryPreference() == null || !DIETS.contains(p.dietaryPreference())) {
            throw ApiException.badRequest("Please select a dietary preference.");
        }

        double height = round1(p.height());
        double weight = round1(p.weight());
        double bmi = NutritionCalculator.bmi(weight, height);
        double bmr = NutritionCalculator.bmr(p.gender(), weight, height, p.age());
        double tdee = NutritionCalculator.tdee(bmr, p.activityLevel());
        double calories = NutritionCalculator.calorieTarget(tdee, p.fitnessGoal(), p.gender());
        double protein = NutritionCalculator.proteinTarget(weight, p.fitnessGoal());
        double fat = NutritionCalculator.fatTarget(calories);
        double carbs = NutritionCalculator.carbTarget(calories, protein, fat);

        userRepository.updateProfile(userId, name, p.age(), p.gender(), height, weight,
                p.activityLevel(), p.fitnessGoal(), p.dietaryPreference(),
                bmi, bmr, tdee, calories, protein, fat, carbs);
        return getProfile(userId);
    }

    /** A warning when the safety minimum had to be used instead of the calculated target. */
    public static String calorieWarning(User user) {
        if (!user.profileCompleted()) return null;
        double raw = NutritionCalculator.rawCalorieTarget(user.tdee(), user.fitnessGoal());
        double minimum = NutritionCalculator.minimumCalories(user.gender());
        if (raw < minimum) {
            return "Your calculated target (" + Math.round(raw) + " kcal) was below the safe minimum, so "
                    + Math.round(minimum) + " kcal is used. Please talk to a doctor or dietitian before following a low-calorie diet.";
        }
        if (user.targetCarbs() != null && user.targetCarbs() <= 0) {
            return "Your protein and fat targets use all of your calories, so the carbohydrate target is 0 g. "
                    + "Please check your profile values.";
        }
        return null;
    }

    private Responses.Profile toResponse(User u) {
        String bmiCategory = u.bmi() == null ? null : NutritionCalculator.bmiCategory(u.bmi());
        return new Responses.Profile(u.name(), u.email(), u.age(), u.gender(), u.height(), u.weight(),
                u.activityLevel(), u.fitnessGoal(), u.dietaryPreference(),
                u.bmi(), bmiCategory, u.bmr(), u.tdee(),
                u.targetCalories(), u.targetProtein(), u.targetFat(), u.targetCarbs(),
                u.profileCompleted(), calorieWarning(u));
    }
}
