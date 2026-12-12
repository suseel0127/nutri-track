package com.nutritrack.repository;

import com.nutritrack.dto.Responses.NutritionTotals;
import com.nutritrack.model.FoodLog;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Every query includes user_id, so a user can only ever see or change their own entries. */
@Repository
public class FoodLogRepository {

    private final JdbcTemplate jdbc;

    public FoodLogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<FoodLog> LOG_MAPPER = (rs, rowNum) -> new FoodLog(
            rs.getLong("id"),
            (Long) rs.getObject("food_id"),
            rs.getString("food_name"),
            rs.getDouble("quantity"),
            rs.getString("measurement_unit"),
            rs.getDouble("quantity_grams"),
            rs.getDouble("calories"),
            rs.getDouble("protein"),
            rs.getDouble("fat"),
            rs.getDouble("carbohydrates"),
            rs.getObject("log_date", LocalDate.class));

    /**
     * Inserts an entry. If this user already sent the same requestId (double click),
     * nothing is inserted and an empty result is returned.
     */
    public Optional<Long> insert(long userId, long foodId, String foodName, double quantity, String unit,
                                 double grams, double calories, double protein, double fat, double carbs,
                                 LocalDate date, String requestId) {
        List<Long> ids = jdbc.queryForList("""
                        INSERT INTO food_logs (user_id, food_id, food_name, quantity, measurement_unit, quantity_grams,
                                               calories, protein, fat, carbohydrates, log_date, request_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (user_id, request_id) DO NOTHING
                        RETURNING id""", Long.class,
                userId, foodId, foodName, quantity, unit, grams, calories, protein, fat, carbs, date, requestId);
        return ids.stream().findFirst();
    }

    public Optional<FoodLog> findById(long userId, long logId) {
        return jdbc.query("SELECT * FROM food_logs WHERE id = ? AND user_id = ?", LOG_MAPPER, logId, userId)
                .stream().findFirst();
    }

    public Optional<FoodLog> findByRequestId(long userId, String requestId) {
        return jdbc.query("SELECT * FROM food_logs WHERE user_id = ? AND request_id = ?", LOG_MAPPER, userId, requestId)
                .stream().findFirst();
    }

    public List<FoodLog> findByDate(long userId, LocalDate date) {
        return jdbc.query("SELECT * FROM food_logs WHERE user_id = ? AND log_date = ? ORDER BY created_at, id",
                LOG_MAPPER, userId, date);
    }

    public int update(long userId, long logId, double quantity, String unit, double grams,
                      double calories, double protein, double fat, double carbs) {
        return jdbc.update("""
                        UPDATE food_logs SET quantity = ?, measurement_unit = ?, quantity_grams = ?,
                               calories = ?, protein = ?, fat = ?, carbohydrates = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ? AND user_id = ?""",
                quantity, unit, grams, calories, protein, fat, carbs, logId, userId);
    }

    public int delete(long userId, long logId) {
        return jdbc.update("DELETE FROM food_logs WHERE id = ? AND user_id = ?", logId, userId);
    }

    /** Daily totals calculated by the database with SUM. */
    public NutritionTotals totalsForDate(long userId, LocalDate date) {
        return jdbc.queryForObject("""
                        SELECT COALESCE(SUM(calories), 0) AS calories, COALESCE(SUM(protein), 0) AS protein,
                               COALESCE(SUM(fat), 0) AS fat, COALESCE(SUM(carbohydrates), 0) AS carbohydrates
                        FROM food_logs WHERE user_id = ? AND log_date = ?""",
                (rs, rowNum) -> new NutritionTotals(rs.getDouble("calories"), rs.getDouble("protein"),
                        rs.getDouble("fat"), rs.getDouble("carbohydrates")),
                userId, date);
    }
}
