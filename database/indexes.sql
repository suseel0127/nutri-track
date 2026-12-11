-- Indexes (PostgreSQL B-Tree). Run after schema.sql:
--   psql -U postgres -d nutritrack -f database/indexes.sql
-- UNIQUE constraints in schema.sql already create indexes for:
--   users(email), foods(source, external_id), food_aliases(food_id, normalized_alias),
--   food_servings(food_id, unit_name), food_logs(user_id, request_id)

-- Alphabetical (dictionary order) listing of foods
CREATE INDEX IF NOT EXISTS idx_food_name ON foods (food_name);

-- Prefix search: WHERE normalized_name LIKE 'pan%'
-- text_pattern_ops lets PostgreSQL use the B-Tree for LIKE 'abc%' searches
CREATE INDEX IF NOT EXISTS idx_food_normalized_name ON foods (normalized_name text_pattern_ops);

-- Alternative name search
CREATE INDEX IF NOT EXISTS idx_alias_name ON food_aliases (normalized_alias text_pattern_ops);
CREATE INDEX IF NOT EXISTS idx_alias_food_id ON food_aliases (food_id);

CREATE INDEX IF NOT EXISTS idx_serving_food_id ON food_servings (food_id);

-- Today's food log for one user
CREATE INDEX IF NOT EXISTS idx_log_user_date ON food_logs (user_id, log_date);

-- Recommendation candidates
CREATE INDEX IF NOT EXISTS idx_food_recommendable ON foods (recommendable) WHERE recommendable = TRUE;
