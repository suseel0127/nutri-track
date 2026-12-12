# Database Design (PostgreSQL)

Database name: `nutritrack`. Scripts: `database/schema.sql`, `database/indexes.sql`.

## ER diagram

```
+------------------+          +---------------------+          +------------------+
|      users       |          |      food_logs      |          |      foods       |
+------------------+          +---------------------+          +------------------+
| PK id            |1        *| PK id               |*        1| PK id            |
|    name          |----------| FK user_id          |----------|    food_name     |
| UQ email         |          | FK food_id (null ok)|          |    normalized_name|
|    password_hash |          |    food_name        |          |    category      |
|    age, gender   |          |    quantity         |          |    preparation_type
|    height, weight|          |    measurement_unit |          |    dietary_classification
|    activity_level|          |    quantity_grams   |          |    calories, protein,
|    fitness_goal  |          |    calories, protein|          |    fat, carbohydrates
|    dietary_pref. |          |    fat, carbohydrates          |    source        |
|    bmi, bmr, tdee|          |    log_date         |          |    external_id   |
|    target_*      |          |    request_id       |          |    data_quality  |
|    profile_completed        | UQ (user_id, request_id)       |    recommendable |
|    created_at    |          |    created_at       |          |    usage_count   |
|    updated_at    |          |    updated_at       |          | UQ (source, external_id)
+------------------+          +---------------------+          +--------+---------+
                                                                   1 |       | 1
                                                     +---------------+       +--------------+
                                                     | *                                  * |
                                          +----------+---------+              +-----------+--------+
                                          |    food_aliases    |              |   food_servings    |
                                          +--------------------+              +--------------------+
                                          | PK id              |              | PK id              |
                                          | FK food_id         |              | FK food_id         |
                                          |    alias_name      |              |    unit_name       |
                                          |    normalized_alias|              |    serving_description
                                          |    language        |              |    grams_per_unit  |
                                          | UQ (food_id,       |              |    source          |
                                          |     normalized_alias)             |    is_estimate     |
                                          +--------------------+              | UQ (food_id, unit_name)
                                                                              +--------------------+
```

Relationships:
- One user has many food log entries (`food_logs.user_id` → `users.id`, `ON DELETE CASCADE`).
- One food appears in many log entries (`food_logs.food_id` → `foods.id`, `ON DELETE SET NULL`). The log keeps its
  own copy of the name and values, so changing or removing a food never changes past entries.
- One food has many alternative names (`food_aliases`, `ON DELETE CASCADE`).
- One food has many serving sizes (`food_servings`, `ON DELETE CASCADE`).

## Tables

### users
| Column | Type | Notes |
|---|---|---|
| id | BIGSERIAL | Primary key |
| name | VARCHAR(100) | Not null |
| email | VARCHAR(150) | Unique, stored in lowercase |
| password_hash | VARCHAR(100) | BCrypt hash |
| age | INT | 18–80 (checked in Java) |
| gender | VARCHAR(10) | MALE / FEMALE (BMR formula) |
| height, weight | NUMERIC(5,1) | cm, kg |
| activity_level, fitness_goal, dietary_preference | VARCHAR(20) | Fixed values |
| bmi, bmr, tdee | NUMERIC | Calculated when the profile is saved |
| target_calories, target_protein, target_fat, target_carbs | NUMERIC | Daily targets |
| profile_completed | BOOLEAN | New users must complete the profile first |
| created_at, updated_at | TIMESTAMP | |

### foods
| Column | Type | Notes |
|---|---|---|
| id | BIGSERIAL | Primary key |
| food_name | VARCHAR(200) | Display name |
| normalized_name | VARCHAR(200) | Lowercase, punctuation removed; used for searching |
| category | VARCHAR(100) | e.g. "Vegetables and Vegetable Products", "Indian - Curries" |
| preparation_type | VARCHAR(30) | Raw, Boiled, Fried, Cooked, ... (raw and cooked are separate rows) |
| dietary_classification | VARCHAR(20) | VEGAN, VEGETARIAN, EGG, NON_VEG, UNKNOWN |
| calories, protein, fat, carbohydrates | NUMERIC | **Per 100 g**, CHECK ≥ 0 |
| source | VARCHAR(30) | USDA_FDC or NUTRITRACK_RECIPE |
| external_id | VARCHAR(50) | USDA fdcId or recipe code |
| data_quality | VARCHAR(30) | REFERENCE, EXTERNAL_API, RECIPE_ESTIMATE |
| recommendable | BOOLEAN | Ready-to-eat foods the recommendation engine may suggest |
| usage_count | INT | Times added to a food log (popularity) |
| created_at, updated_at | TIMESTAMP | |

### food_aliases
`alias_name` (e.g. "Vankaya"), `normalized_alias` ("vankaya"), `language` (English/Hindi/Telugu/...).

### food_servings
`unit_name` (cup, piece, tbsp, tsp, ml), `serving_description` ("1 medium idli"), `grams_per_unit` (40),
`source`, `is_estimate`.

### food_logs
Snapshot of each food eaten: name, quantity, unit, grams, calories, protein, fat, carbohydrates, `log_date`
(Asia/Kolkata date). `request_id` is a random id from the browser; `UNIQUE (user_id, request_id)` makes a double
click save only one entry.

## Indexes

| Index | Columns | Used by |
|---|---|---|
| users_email_key (unique) | users(email) | Login, duplicate email check |
| idx_food_name | foods(food_name) | Alphabetical listing |
| idx_food_normalized_name | foods(normalized_name text_pattern_ops) | Exact and prefix search |
| uq_food_source_external (unique) | foods(source, external_id) | Duplicate import prevention |
| idx_food_recommendable (partial) | foods(recommendable) WHERE recommendable | Recommendation candidates |
| idx_alias_name | food_aliases(normalized_alias text_pattern_ops) | Alternative name search |
| idx_alias_food_id | food_aliases(food_id) | Aliases of a food |
| uq_alias_per_food (unique) | food_aliases(food_id, normalized_alias) | No duplicate aliases |
| idx_serving_food_id | food_servings(food_id) | Units of a food |
| uq_serving_unit (unique) | food_servings(food_id, unit_name) | One size per unit per food |
| idx_log_user_date | food_logs(user_id, log_date) | Today's log and daily totals |
| uq_log_request (unique) | food_logs(user_id, request_id) | Double-submit protection |

Check that an index is used:
```sql
EXPLAIN SELECT * FROM foods WHERE normalized_name LIKE 'pan%';
-- Index Scan / Bitmap Index Scan using idx_food_normalized_name
```

## Sample queries

```sql
-- Alphabetical list (dictionary order)
SELECT food_name FROM foods ORDER BY food_name ASC LIMIT 20;

-- Prefix search (autocomplete)
SELECT food_name FROM foods WHERE normalized_name LIKE 'pa%' ORDER BY usage_count DESC, food_name LIMIT 10;

-- Alternative name search
SELECT f.food_name, a.alias_name FROM food_aliases a JOIN foods f ON f.id = a.food_id
WHERE a.normalized_alias = 'vankaya';

-- Today's totals for a user
SELECT COALESCE(SUM(calories), 0), COALESCE(SUM(protein), 0), COALESCE(SUM(fat), 0), COALESCE(SUM(carbohydrates), 0)
FROM food_logs WHERE user_id = 1 AND log_date = CURRENT_DATE;

-- Popularity update (atomic)
UPDATE foods SET usage_count = usage_count + 1 WHERE id = 42;

-- Insert an imported food only once
INSERT INTO foods (...) VALUES (...) ON CONFLICT (source, external_id) DO NOTHING RETURNING id;

-- Number of foods by source
SELECT data_quality, COUNT(*) FROM foods GROUP BY data_quality;
```
