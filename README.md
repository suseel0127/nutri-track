# NutriTrack – AI Powered Calorie and Nutrition Tracker

A full-stack web application that calculates a user's daily calorie and nutrient needs, tracks the food they
eat, and suggests suitable foods for the rest of the day. Built as a B.Tech CSE mini project.

| Layer    | Technology |
|----------|------------|
| Frontend | HTML, CSS, JavaScript (Fetch API), no frameworks |
| Backend  | Java 17+, Spring Boot 3.5 (Spring Web, Spring JDBC / JdbcTemplate, Spring Security) |
| Database | PostgreSQL (JDBC, HikariCP connection pool) |
| Food API | USDA FoodData Central (free, public domain data) |

> The original brief asked for MySQL. This project uses **PostgreSQL** instead (project decision).
> All SQL is standard and the code uses plain JDBC, so switching back is mostly a driver and DDL change.

## Features

- Registration and login (BCrypt password hashing, session login, CSRF protection, login rate limiting)
- Profile: age, sex, height, weight, activity level, goal (Weight Loss / Maintain / Lean Bulk / Bulk), diet
- BMI, BMR (Mifflin-St Jeor), TDEE and daily calorie, protein, fat and carbohydrate targets
- **6,909 foods** in the starting database: 6,862 from USDA SR Legacy + 47 Indian dishes (recipe estimates)
- Search by English, Hindi or Telugu names (386 alternative names), prefix search, typo-tolerant search
  (Levenshtein distance), with suggestions as you type (400 ms debounce)
- Online search in the USDA database; chosen foods are saved permanently for all users
  (automatic database expansion), with caching, negative caching, request coalescing and rate limiting
- Measurement units: grams, cups, pieces, tablespoons, teaspoons, millilitres (where reliable data exists)
- Daily food log: add, edit, delete; double-click protection
- Dashboard with progress bars, nutrition analysis messages and rule-based food recommendations
  that can be added with one click

## Quick start (Windows)

You need: **JDK 17 or newer**, **Maven**, **PostgreSQL**. Full step-by-step guide:
[documentation/SETUP_GUIDE.md](documentation/SETUP_GUIDE.md).

1. Copy `local.properties.example` to `local.properties` and put in your PostgreSQL password
   (and optionally a USDA API key).
2. Create the database and load the food data (asks for your PostgreSQL password):
   ```powershell
   powershell -ExecutionPolicy Bypass -File database\setup.ps1
   ```
   If `psql` is not on your PATH, add `-PsqlPath "C:\Program Files\PostgreSQL\18\bin\psql.exe"`.
3. Start the application:
   ```powershell
   mvn spring-boot:run
   ```
4. Open http://localhost:8080, register, log in, fill in your profile.

Run the unit tests with `mvn test`.

## Project structure

```
pom.xml                         Maven build file
local.properties.example        Template for your private settings
database/
  create_database.sql           CREATE DATABASE nutritrack
  schema.sql                    Tables (users, foods, food_aliases, food_servings, food_logs)
  indexes.sql                   B-Tree indexes
  food_data.sql                 6,909 foods (generated)
  food_aliases.sql              Alternative names (generated)
  food_servings.sql             Serving sizes (generated)
  setup.ps1                     Runs all of the above
  DATA_SOURCES.md               Where the food data comes from, licence, attribution
  tools/                        Generator program + recipe and alias lists
src/main/java/com/nutritrack/
  controller/                   REST endpoints
  service/                      Business logic (auth, profile, search, import, log, dashboard, recommendations,
                                cache, rate limits, USDA API client)
  repository/                   SQL with JdbcTemplate
  model/ dto/                   Data classes (Java records)
  config/                       Security rules, overload filter
  exception/                    Error handling
  util/                         NutritionCalculator, LevenshteinDistance, SearchNormalizer, ExpiringCache
src/main/resources/
  application.properties        Settings
  static/                       HTML pages, css/style.css, js/*.js
src/test/java/                  JUnit tests
load-testing/                   Apache JMeter test plan
documentation/                  Setup guide, report content, API, database, architecture, testing, viva Q&A
```

## Documentation

| Document | Contents |
|----------|----------|
| [SETUP_GUIDE.md](documentation/SETUP_GUIDE.md) | Installing Java, Maven, PostgreSQL, VS Code; running; troubleshooting |
| [PROJECT_EXPLANATION.md](documentation/PROJECT_EXPLANATION.md) | Project report content (introduction, objectives, proposed system, ...) |
| [ARCHITECTURE.md](documentation/ARCHITECTURE.md) | Architecture diagram and workflows |
| [ALGORITHMS.md](documentation/ALGORITHMS.md) | BMI, BMR, TDEE, macros, search, Levenshtein, caching, recommendations |
| [DATABASE_DESIGN.md](documentation/DATABASE_DESIGN.md) | ER diagram, tables, keys, indexes, sample queries |
| [API_DOCUMENTATION.md](documentation/API_DOCUMENTATION.md) | Every REST endpoint with examples |
| [TESTING_GUIDE.md](documentation/TESTING_GUIDE.md) | Unit tests, manual test cases, load testing |
| [BACKUP_RESTORE.md](documentation/BACKUP_RESTORE.md) | pg_dump / pg_restore |
| [KNOWN_LIMITATIONS.md](documentation/KNOWN_LIMITATIONS.md) | What is estimated, untested or out of scope |
| [VIVA_QUESTIONS.md](documentation/VIVA_QUESTIONS.md) | Interview and viva questions with answers |
| [DATA_SOURCES.md](database/DATA_SOURCES.md) | Food data sources and licence |

## Screenshots

Take these screenshots after running the project and save them in a `screenshots/` folder for your report:

1. `home.png` – Home page
2. `register.png` – Registration page with a validation message
3. `login.png` – Login page
4. `profile.png` – Profile page with calculated BMI, BMR, TDEE and targets
5. `dashboard.png` – Dashboard with calorie and macronutrient progress bars
6. `food-log.png` – Today's food log with Edit and Delete buttons
7. `recommendations.png` – Recommended foods with the Add Food panel open
8. `search-typo.png` – Add Food page showing "panner" finding Paneer
9. `search-alias.png` – Searching "vankaya" finding Eggplant (Brinjal)
10. `online-search.png` – Online USDA results with "already in database" tags
11. `mobile.png` – Dashboard on a phone-sized screen

## Disclaimer

Targets and food values are estimates for healthy adults. They are not medical advice and are not suitable for
children, pregnancy, breastfeeding or medically supervised diets.

Food data: U.S. Department of Agriculture, Agricultural Research Service. FoodData Central, 2019. fdc.nal.usda.gov.
