package com.nutritrack.service;

import com.nutritrack.dto.Requests;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.Food;
import com.nutritrack.model.FoodLog;
import com.nutritrack.model.FoodServing;
import com.nutritrack.repository.FoodLogRepository;
import com.nutritrack.repository.FoodRepository;
import com.nutritrack.util.NutritionCalculator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Adding, editing and deleting entries in today's food log. */
@Service
public class FoodLogService {

    public static final String GRAMS = "g";
    private static final double MAX_GRAMS = 5000;
    private static final double MAX_UNITS = 50;
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    private final FoodLogRepository foodLogRepository;
    private final FoodRepository foodRepository;
    private final ZoneId zone;

    public FoodLogService(FoodLogRepository foodLogRepository, FoodRepository foodRepository,
                          @Value("${app.time-zone}") String timeZone) {
        this.foodLogRepository = foodLogRepository;
        this.foodRepository = foodRepository;
        this.zone = ZoneId.of(timeZone);
    }

    /** "Today" in the application time zone (Asia/Kolkata). A new day starts an empty log. */
    public LocalDate today() {
        return LocalDate.now(zone);
    }

    public List<FoodLog> getToday(long userId) {
        return foodLogRepository.findByDate(userId, today());
    }

    /**
     * Adds a food. The nutrition values are calculated here from the food record in the
     * database; values sent by the browser are never trusted.
     * Inserting the log and increasing the food's popularity happen in one transaction.
     */
    @Transactional
    public FoodLog addFood(long userId, Requests.AddFood request) {
        String requestId = request.requestId();
        if (requestId == null || !REQUEST_ID_PATTERN.matcher(requestId).matches()) {
            throw ApiException.badRequest("Invalid request. Please refresh the page and try again.");
        }
        if (request.foodId() == null) throw ApiException.badRequest("Please choose a food.");
        Food food = foodRepository.findById(request.foodId())
                .orElseThrow(() -> ApiException.notFound("Food not found."));

        String unit = request.unit() == null ? GRAMS : request.unit();
        double grams = gramsFor(food.id(), unit, request.quantity());

        // Same click received twice? Return the entry that was already saved.
        Optional<FoodLog> alreadySaved = foodLogRepository.findByRequestId(userId, requestId);
        if (alreadySaved.isPresent()) return alreadySaved.get();

        Optional<Long> newId = foodLogRepository.insert(userId, food.id(), food.foodName(),
                request.quantity(), unit, grams,
                NutritionCalculator.forQuantity(food.calories(), grams),
                NutritionCalculator.forQuantity(food.protein(), grams),
                NutritionCalculator.forQuantity(food.fat(), grams),
                NutritionCalculator.forQuantity(food.carbohydrates(), grams),
                today(), requestId);

        if (newId.isEmpty()) {
            // A duplicate request was saved a moment earlier by another thread
            return foodLogRepository.findByRequestId(userId, requestId).orElseThrow();
        }
        foodRepository.incrementUsage(food.id());
        return foodLogRepository.findById(userId, newId.get()).orElseThrow();
    }

    /** Changes the quantity. The saved snapshot is scaled, so later food data changes do not affect it. */
    public FoodLog updateFood(long userId, long logId, Requests.EditFood request) {
        FoodLog old = findTodayEntry(userId, logId);
        String unit = request.unit() == null ? GRAMS : request.unit();

        double grams;
        if (old.foodId() != null) {
            grams = gramsFor(old.foodId(), unit, request.quantity());
        } else {
            if (!GRAMS.equals(unit)) throw ApiException.badRequest("Only grams can be used for this entry.");
            grams = gramsFor(null, GRAMS, request.quantity());
        }

        double factor = grams / old.quantityGrams();
        foodLogRepository.update(userId, logId, request.quantity(), unit, grams,
                old.calories() * factor, old.protein() * factor, old.fat() * factor, old.carbohydrates() * factor);
        return foodLogRepository.findById(userId, logId).orElseThrow();
    }

    public void deleteFood(long userId, long logId) {
        findTodayEntry(userId, logId);
        foodLogRepository.delete(userId, logId);
    }

    /** Finds an entry that belongs to this user and is from today. */
    private FoodLog findTodayEntry(long userId, long logId) {
        FoodLog entry = foodLogRepository.findById(userId, logId)
                .orElseThrow(() -> ApiException.notFound("Food entry not found."));
        if (!entry.logDate().equals(today())) {
            throw ApiException.badRequest("Only today's entries can be changed.");
        }
        return entry;
    }

    /** Converts a quantity in any supported unit into grams. */
    public double gramsFor(Long foodId, String unit, Double quantity) {
        if (quantity == null || quantity <= 0 || quantity.isNaN() || quantity.isInfinite()) {
            throw ApiException.badRequest("Please enter a quantity greater than 0.");
        }
        if (GRAMS.equals(unit)) {
            if (quantity > MAX_GRAMS) throw ApiException.badRequest("Please enter at most 5000 g.");
            return round2(quantity);
        }

        FoodServing serving = foodId == null ? null : foodRepository.findServings(foodId).stream()
                .filter(s -> s.unitName().equals(unit)).findFirst().orElse(null);
        if (serving == null) {
            throw ApiException.badRequest("This measurement unit is not available for this food. Please use grams.");
        }
        double maxQuantity = "ml".equals(unit) ? MAX_GRAMS : MAX_UNITS;
        if (quantity > maxQuantity) {
            throw ApiException.badRequest("Please enter at most " + (long) maxQuantity + " " + unit + ".");
        }
        double grams = quantity * serving.gramsPerUnit();
        if (grams > MAX_GRAMS) throw ApiException.badRequest("That portion is too large (more than 5 kg).");
        return round2(grams);
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
