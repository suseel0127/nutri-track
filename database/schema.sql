-- NutriTrack database tables (PostgreSQL)
-- Run while connected to the nutritrack database:
--   psql -U postgres -d nutritrack -f database/schema.sql
-- All nutrition values in the foods table are per 100 grams.

CREATE TABLE IF NOT EXISTS users (
    id                 BIGSERIAL PRIMARY KEY,
    name               VARCHAR(100) NOT NULL,
    email              VARCHAR(150) NOT NULL UNIQUE,   -- stored in lowercase
    password_hash      VARCHAR(100) NOT NULL,          -- BCrypt hash, never the plain password
    age                INT,
    gender             VARCHAR(10),                    -- MALE or FEMALE (used in BMR formula)
    height             NUMERIC(5,1),                   -- centimetres
    weight             NUMERIC(5,1),                   -- kilograms
    activity_level     VARCHAR(20),
    fitness_goal       VARCHAR(20),
    dietary_preference VARCHAR(20),
    bmi                NUMERIC(5,2),
    bmr                NUMERIC(7,2),
    tdee               NUMERIC(7,2),
    target_calories    NUMERIC(7,2),
    target_protein     NUMERIC(6,2),
    target_fat         NUMERIC(6,2),
    target_carbs       NUMERIC(6,2),
    profile_completed  BOOLEAN NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS foods (
    id                     BIGSERIAL PRIMARY KEY,
    food_name              VARCHAR(200) NOT NULL,
    normalized_name        VARCHAR(200) NOT NULL,      -- lowercase, punctuation removed, used for searching
    category               VARCHAR(100),
    preparation_type       VARCHAR(30)  NOT NULL DEFAULT 'Not specified',
    dietary_classification VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN', -- VEGAN, VEGETARIAN, EGG, NON_VEG, UNKNOWN
    calories               NUMERIC(7,2) NOT NULL CHECK (calories >= 0),
    protein                NUMERIC(6,2) NOT NULL CHECK (protein >= 0),
    fat                    NUMERIC(6,2) NOT NULL CHECK (fat >= 0),
    carbohydrates          NUMERIC(6,2) NOT NULL CHECK (carbohydrates >= 0),
    source                 VARCHAR(30)  NOT NULL,      -- USDA_FDC or NUTRITRACK_RECIPE
    external_id            VARCHAR(50),                -- USDA fdcId, or recipe code
    data_quality           VARCHAR(30)  NOT NULL,      -- REFERENCE, EXTERNAL_API, RECIPE_ESTIMATE
    recommendable          BOOLEAN NOT NULL DEFAULT FALSE, -- common ready-to-eat foods used for recommendations
    usage_count            INT NOT NULL DEFAULT 0,
    created_at             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_food_source_external UNIQUE (source, external_id)
);

CREATE TABLE IF NOT EXISTS food_aliases (
    id               BIGSERIAL PRIMARY KEY,
    food_id          BIGINT NOT NULL REFERENCES foods(id) ON DELETE CASCADE,
    alias_name       VARCHAR(100) NOT NULL,
    normalized_alias VARCHAR(100) NOT NULL,
    language         VARCHAR(20)  NOT NULL DEFAULT 'English',
    CONSTRAINT uq_alias_per_food UNIQUE (food_id, normalized_alias)
);

CREATE TABLE IF NOT EXISTS food_servings (
    id                  BIGSERIAL PRIMARY KEY,
    food_id             BIGINT NOT NULL REFERENCES foods(id) ON DELETE CASCADE,
    unit_name           VARCHAR(20)  NOT NULL,          -- cup, piece, tbsp, tsp, ml
    serving_description VARCHAR(150) NOT NULL,
    grams_per_unit      NUMERIC(8,3) NOT NULL CHECK (grams_per_unit > 0),
    source              VARCHAR(60)  NOT NULL,
    is_estimate         BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_serving_unit UNIQUE (food_id, unit_name)
);

CREATE TABLE IF NOT EXISTS food_logs (
    id               BIGSERIAL PRIMARY KEY,
    user_id          BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- If a food is ever removed, the log keeps its own copy of the values
    food_id          BIGINT REFERENCES foods(id) ON DELETE SET NULL,
    food_name        VARCHAR(200) NOT NULL,
    quantity         NUMERIC(8,2) NOT NULL CHECK (quantity > 0),
    measurement_unit VARCHAR(20)  NOT NULL,
    quantity_grams   NUMERIC(8,2) NOT NULL CHECK (quantity_grams > 0),
    calories         NUMERIC(8,2) NOT NULL,
    protein          NUMERIC(7,2) NOT NULL,
    fat              NUMERIC(7,2) NOT NULL,
    carbohydrates    NUMERIC(7,2) NOT NULL,
    log_date         DATE NOT NULL,
    request_id       VARCHAR(64)  NOT NULL,             -- stops the same click being saved twice
    created_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_log_request UNIQUE (user_id, request_id)
);
