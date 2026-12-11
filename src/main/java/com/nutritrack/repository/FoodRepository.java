package com.nutritrack.repository;

import com.nutritrack.model.Food;
import com.nutritrack.model.FoodServing;
import com.nutritrack.util.SearchNormalizer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Repository
public class FoodRepository {

    private final JdbcTemplate jdbc;

    public FoodRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Food> FOOD_MAPPER = (rs, rowNum) -> new Food(
            rs.getLong("id"),
            rs.getString("food_name"),
            rs.getString("category"),
            rs.getString("preparation_type"),
            rs.getString("dietary_classification"),
            rs.getDouble("calories"),
            rs.getDouble("protein"),
            rs.getDouble("fat"),
            rs.getDouble("carbohydrates"),
            rs.getString("source"),
            rs.getString("external_id"),
            rs.getString("data_quality"),
            rs.getInt("usage_count"));

    private static final RowMapper<FoodServing> SERVING_MAPPER = (rs, rowNum) -> new FoodServing(
            rs.getString("unit_name"),
            rs.getString("serving_description"),
            rs.getDouble("grams_per_unit"),
            rs.getString("source"),
            rs.getBoolean("is_estimate"));

    /** A food together with the alternative name that matched the search (may be null). */
    public record FoodMatch(Food food, String matchedAlias) {
    }

    private static final RowMapper<FoodMatch> MATCH_MAPPER = (rs, rowNum) ->
            new FoodMatch(FOOD_MAPPER.mapRow(rs, rowNum), rs.getString("matched_alias"));

    public Optional<Food> findById(long id) {
        return jdbc.query("SELECT * FROM foods WHERE id = ?", FOOD_MAPPER, id).stream().findFirst();
    }

    public Optional<Food> findBySourceAndExternalId(String source, String externalId) {
        return jdbc.query("SELECT * FROM foods WHERE source = ? AND external_id = ?", FOOD_MAPPER, source, externalId)
                .stream().findFirst();
    }

    // ---------- search queries (all use the B-Tree indexes on normalized_name / normalized_alias) ----------

    public List<FoodMatch> findByExactName(String normalized, int limit) {
        return jdbc.query("""
                SELECT f.*, NULL AS matched_alias FROM foods f
                WHERE f.normalized_name = ?
                ORDER BY f.usage_count DESC, f.food_name ASC LIMIT ?""", MATCH_MAPPER, normalized, limit);
    }

    public List<FoodMatch> findByExactAlias(String normalized, int limit) {
        return jdbc.query("""
                SELECT f.*, a.alias_name AS matched_alias FROM food_aliases a JOIN foods f ON f.id = a.food_id
                WHERE a.normalized_alias = ?
                ORDER BY f.usage_count DESC, f.food_name ASC LIMIT ?""", MATCH_MAPPER, normalized, limit);
    }

    /**
     * Prefix match on food names AND alternative names, e.g. "pa" -> Paneer, Papaya, Paratha.
     * Order: most used first, then common foods by name, then alternative names, then other foods, then A-Z.
     */
    public List<FoodMatch> findByPrefix(String normalized, int limit) {
        String pattern = SearchNormalizer.escapeLike(normalized) + "%";
        return jdbc.query("""
                SELECT * FROM (
                    SELECT f.*, NULL AS matched_alias FROM foods f
                    WHERE f.normalized_name LIKE ? ESCAPE '\\'
                    UNION ALL
                    SELECT f.*, a.alias_name AS matched_alias FROM food_aliases a JOIN foods f ON f.id = a.food_id
                    WHERE a.normalized_alias LIKE ? ESCAPE '\\'
                ) matches
                ORDER BY usage_count DESC,
                         CASE WHEN matched_alias IS NULL AND recommendable THEN 0
                              WHEN matched_alias IS NOT NULL THEN 1 ELSE 2 END,
                         LOWER(COALESCE(matched_alias, food_name)) ASC
                LIMIT ?""", MATCH_MAPPER, pattern, pattern, limit);
    }

    /** Partial match: every word must appear somewhere in the name, e.g. "chicken roasted". */
    public List<FoodMatch> findByAllWords(List<String> words, int limit) {
        StringBuilder sql = new StringBuilder("SELECT f.*, NULL AS matched_alias FROM foods f WHERE TRUE");
        List<Object> params = new ArrayList<>();
        for (String word : words) {
            sql.append(" AND f.normalized_name LIKE ? ESCAPE '\\'");
            params.add("%" + SearchNormalizer.escapeLike(word) + "%");
        }
        sql.append(" ORDER BY f.usage_count DESC, f.recommendable DESC, LENGTH(f.food_name) ASC, f.food_name ASC LIMIT ?");
        params.add(limit);
        return jdbc.query(sql.toString(), MATCH_MAPPER, params.toArray());
    }

    /** All names and alternative names, used to build the word list for typo correction. */
    public List<String> findAllSearchNames() {
        return jdbc.queryForList("SELECT normalized_name FROM foods UNION SELECT normalized_alias FROM food_aliases",
                String.class);
    }

    // ---------- details ----------

    public List<FoodServing> findServings(long foodId) {
        return jdbc.query("SELECT * FROM food_servings WHERE food_id = ? ORDER BY unit_name", SERVING_MAPPER, foodId);
    }

    public List<String> findAliases(long foodId) {
        return jdbc.queryForList("SELECT alias_name FROM food_aliases WHERE food_id = ? ORDER BY alias_name",
                String.class, foodId);
    }

    /** Ready-to-eat foods that match the user's dietary preference (recommendation candidates). */
    public List<Food> findRecommendable(List<String> dietClasses) {
        String placeholders = String.join(",", Collections.nCopies(dietClasses.size(), "?"));
        return jdbc.query("SELECT * FROM foods WHERE recommendable = TRUE AND calories > 0"
                + " AND dietary_classification IN (" + placeholders + ")", FOOD_MAPPER, dietClasses.toArray());
    }

    /** Piece sizes of all recommendable foods, in one query: food id -> serving. */
    public Map<Long, FoodServing> findPieceServingsOfRecommendable() {
        Map<Long, FoodServing> result = new HashMap<>();
        jdbc.query("""
                SELECT s.* FROM food_servings s JOIN foods f ON f.id = s.food_id
                WHERE f.recommendable = TRUE AND s.unit_name = 'piece'""", rs -> {
            result.put(rs.getLong("food_id"), SERVING_MAPPER.mapRow(rs, 0));
        });
        return result;
    }

    /** Atomic update, so two users adding food at the same time never lose a count. */
    public void incrementUsage(long foodId) {
        jdbc.update("UPDATE foods SET usage_count = usage_count + 1 WHERE id = ?", foodId);
    }

    /** Which of these USDA ids are already saved locally? Returns fdcId -> local food id. */
    public Map<String, Long> findLocalIdsForExternalIds(String source, List<String> externalIds) {
        Map<String, Long> result = new HashMap<>();
        if (externalIds.isEmpty()) return result;
        String placeholders = String.join(",", Collections.nCopies(externalIds.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(source);
        params.addAll(externalIds);
        jdbc.query("SELECT id, external_id FROM foods WHERE source = ? AND external_id IN (" + placeholders + ")",
                rs -> {
                    result.put(rs.getString("external_id"), rs.getLong("id"));
                }, params.toArray());
        return result;
    }

    public Optional<Food> findSimilarByName(String normalizedName, double calories) {
        return jdbc.query("SELECT * FROM foods WHERE normalized_name = ? AND ABS(calories - ?) <= 1",
                FOOD_MAPPER, normalizedName, calories).stream().findFirst();
    }

    /**
     * Saves a food imported from the online API, with its servings, in one transaction.
     * The UNIQUE (source, external_id) constraint is the final protection against two users
     * importing the same food at the same moment: the second insert does nothing.
     */
    @Transactional
    public long saveImportedFood(Food food, String normalizedName, List<FoodServing> servings) {
        List<Long> ids = jdbc.queryForList("""
                        INSERT INTO foods (food_name, normalized_name, category, preparation_type, dietary_classification,
                                           calories, protein, fat, carbohydrates, source, external_id, data_quality)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (source, external_id) DO NOTHING
                        RETURNING id""", Long.class,
                food.foodName(), normalizedName, food.category(), food.preparationType(), food.dietaryClassification(),
                food.calories(), food.protein(), food.fat(), food.carbohydrates(),
                food.source(), food.externalId(), food.dataQuality());

        if (ids.isEmpty()) {
            // Someone else saved it first: return the existing record
            return findBySourceAndExternalId(food.source(), food.externalId()).orElseThrow().id();
        }
        long foodId = ids.get(0);
        for (FoodServing s : servings) {
            jdbc.update("""
                            INSERT INTO food_servings (food_id, unit_name, serving_description, grams_per_unit, source, is_estimate)
                            VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (food_id, unit_name) DO NOTHING""",
                    foodId, s.unitName(), s.servingDescription(), s.gramsPerUnit(), s.source(), s.estimate());
        }
        return foodId;
    }
}
