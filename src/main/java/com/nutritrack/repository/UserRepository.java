package com.nutritrack.repository;

import com.nutritrack.model.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@Repository
public class UserRepository {

    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<User> USER_MAPPER = (rs, rowNum) -> new User(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getString("email"),
            rs.getString("password_hash"),
            (Integer) rs.getObject("age"),
            rs.getString("gender"),
            getDouble(rs, "height"),
            getDouble(rs, "weight"),
            rs.getString("activity_level"),
            rs.getString("fitness_goal"),
            rs.getString("dietary_preference"),
            getDouble(rs, "bmi"),
            getDouble(rs, "bmr"),
            getDouble(rs, "tdee"),
            getDouble(rs, "target_calories"),
            getDouble(rs, "target_protein"),
            getDouble(rs, "target_fat"),
            getDouble(rs, "target_carbs"),
            rs.getBoolean("profile_completed"));

    /** Reads a NUMERIC column that may be NULL. */
    static Double getDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    public Optional<User> findByEmail(String email) {
        List<User> users = jdbc.query("SELECT * FROM users WHERE email = ?", USER_MAPPER, email);
        return users.stream().findFirst();
    }

    public Optional<User> findById(long id) {
        List<User> users = jdbc.query("SELECT * FROM users WHERE id = ?", USER_MAPPER, id);
        return users.stream().findFirst();
    }

    public boolean existsByEmail(String email) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email);
        return count != null && count > 0;
    }

    public void insert(String name, String email, String passwordHash) {
        jdbc.update("INSERT INTO users (name, email, password_hash) VALUES (?, ?, ?)", name, email, passwordHash);
    }

    public void updateProfile(long id, String name, int age, String gender, double height, double weight,
                              String activityLevel, String fitnessGoal, String dietaryPreference,
                              double bmi, double bmr, double tdee,
                              double targetCalories, double targetProtein, double targetFat, double targetCarbs) {
        jdbc.update("""
                        UPDATE users SET name = ?, age = ?, gender = ?, height = ?, weight = ?,
                               activity_level = ?, fitness_goal = ?, dietary_preference = ?,
                               bmi = ?, bmr = ?, tdee = ?,
                               target_calories = ?, target_protein = ?, target_fat = ?, target_carbs = ?,
                               profile_completed = TRUE, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ?""",
                name, age, gender, height, weight, activityLevel, fitnessGoal, dietaryPreference,
                bmi, bmr, tdee, targetCalories, targetProtein, targetFat, targetCarbs, id);
    }
}
