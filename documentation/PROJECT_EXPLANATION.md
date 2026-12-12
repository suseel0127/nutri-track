# NutriTrack – Project Report Content

*AI Powered Calorie and Nutrition Tracker – B.Tech CSE Mini Project*

## Abstract

NutriTrack is a web application that helps adults understand how much energy and nutrition they need each day and
keep track of what they eat. From the user's age, sex, height, weight, activity level and fitness goal, it
calculates Body Mass Index (BMI), Basal Metabolic Rate (BMR), Total Daily Energy Expenditure (TDEE) and daily
targets for calories, protein, fat and carbohydrates. Users search a database of nearly 7,000 foods (including
Indian dishes and Hindi/Telugu food names), log what they eat in grams, pieces, cups or spoons, and see their
progress on a dashboard. A rule-based recommendation engine suggests foods and portion sizes that fit the
remaining needs for the day and the user's dietary preference. When a food is missing, the user can search the
USDA FoodData Central online database; the chosen food is saved permanently, so the local database grows with
real usage. The system is built with HTML, CSS and JavaScript on the frontend, Java Spring Boot on the backend and
PostgreSQL as the database, connected through JDBC.

## 1. Introduction

Unhealthy eating habits and lack of awareness about food quantity contribute to weight problems. Many people do
not know how many calories they need, or how many calories and how much protein are in common foods such as rice,
dal, idli or chapati. Tracking food intake against a personal target is a simple and proven way to build
awareness.

NutriTrack combines a nutrition calculator, a food database and a daily food diary into one easy web application,
with special attention to Indian foods and Indian language food names.

## 2. Problem Statement

To design and develop a web-based system that:
- estimates a person's daily calorie and macronutrient requirements from personal data and fitness goal,
- lets the user find foods quickly (even with spelling mistakes or regional names) and record daily intake,
- shows how much of each target has been consumed and what remains, and
- gives simple, personalised food suggestions,

while being secure, reasonably fast for many users, and able to grow its food database without manual data entry.

## 3. Objectives

1. Secure registration and login with hashed passwords and session-based authentication.
2. Calculate BMI, BMR (Mifflin-St Jeor), TDEE and goal-based calorie and macronutrient targets.
3. Provide a large, reliable food database with Indian dishes and alternative names.
4. Implement fast search: indexed prefix search, alternative names, partial match and typo tolerance.
5. Integrate an external food API and save chosen foods permanently (automatic database expansion).
6. Reduce external API usage with caching, negative caching, request coalescing and rate limits.
7. Support practical measurement units (pieces, cups, spoons, millilitres) besides grams.
8. Show a dashboard with targets, consumption, remaining values and progress bars.
9. Generate rule-based food recommendations that respect the user's dietary preference.

## 4. Existing System and Its Limitations

- **Manual tracking** (notebooks, spreadsheets): users must look up nutrition values themselves; slow and error-prone.
- **Popular commercial apps**: often have poor coverage of Indian home-cooked dishes, do not understand regional
  names (e.g. "vankaya" for brinjal), contain many user-entered duplicates with inconsistent values, and keep key
  features behind subscriptions.
- **Generic calculators**: give a calorie number but do not track food or suggest what to eat.

## 5. Proposed System

A single web application that:
- calculates personalised targets and recalculates them whenever the profile changes,
- stores ~7,000 foods with values standardised per 100 g, from a public-domain reference dataset plus documented
  recipe estimates for Indian dishes,
- searches by English, Hindi and Telugu names and corrects typos,
- fetches missing foods from USDA FoodData Central and stores them for all users,
- tracks daily intake and shows progress, analysis messages and recommendations.

## 6. Modules

| Module | Description |
|--------|-------------|
| Authentication | Register, login, logout; BCrypt, sessions, CSRF, login rate limiting |
| Profile | Personal data, activity, goal, diet; calculation of BMI/BMR/TDEE/targets |
| Food Database | Foods, alternative names, serving sizes |
| Food Search | Exact, alternative name, prefix, partial and typo-tolerant search, pagination |
| Online Food Search | USDA API client, caching, coalescing, rate limits, import with validation |
| Food Log | Add, edit, delete today's entries; unit conversion; duplicate submission protection |
| Dashboard | One API returning all dashboard data |
| Recommendation Engine | Rule-based ranking of foods and portion sizes |
| Health Monitoring | `/api/health` for application and database status |

## 7. Technology Stack

| Part | Technology | Why |
|------|------------|-----|
| Frontend | HTML5, CSS3, JavaScript (Fetch API) | Simple, runs in every browser, no build step |
| Backend | Java, Spring Boot 3.5 | Widely used, embedded Tomcat, easy REST APIs |
| Data access | Spring JDBC (JdbcTemplate) | Plain SQL that is easy to understand and explain |
| Security | Spring Security, BCrypt | Sessions, CSRF protection and password hashing built in |
| Database | PostgreSQL | Reliable open-source relational database, B-Tree indexes, transactions |
| Connection pool | HikariCP | Reuses database connections (default in Spring Boot) |
| External API | USDA FoodData Central | Free, public-domain nutrition data |
| Testing | JUnit 5, Apache JMeter | Unit tests and load tests |

## 8. System Workflow

**New user:** Register → Login → Profile setup → Dashboard
**Existing user:** Login → Dashboard

**Adding food:** Add Food page → type at least 2 letters → suggestions appear after 400 ms → choose a food →
choose quantity and unit → see the nutrition preview → Add Food → the server recalculates the values from its own
data and saves them → dashboard totals update.

**Food not found:** Search more foods online → USDA results → choose one → server fetches the details from USDA,
validates and saves → the food is now in the local database for every user.

See [ARCHITECTURE.md](ARCHITECTURE.md) for diagrams and [ALGORITHMS.md](ALGORITHMS.md) for formulas.

## 9. Database Design

Five tables: `users`, `foods`, `food_aliases`, `food_servings`, `food_logs`.
See [DATABASE_DESIGN.md](DATABASE_DESIGN.md) for the ER diagram, keys and indexes.

## 10. Security

- Passwords hashed with BCrypt (random salt), never stored or returned in plain text.
- Session-based login; new session id after login (prevents session fixation); HttpOnly, SameSite cookies.
- CSRF token required for every POST, PUT and DELETE.
- All SQL uses parameters (`?`), so user input can never change a query (prevents SQL injection).
- The user id is always taken from the session; every food-log query includes `user_id`, so users cannot read or
  change each other's data by changing an id.
- The browser only inserts text with `textContent`, never HTML (prevents XSS).
- Server-side validation of every input; consistent JSON errors without stack traces.
- The USDA API key is read from a private settings file and sent in a request header; it never reaches the browser.
- Login is temporarily blocked after 5 wrong passwords.

## 11. Advantages

- Personal targets based on standard formulas; recalculated automatically.
- Large reliable food database with Indian dishes and Indian language names.
- Typo-tolerant search and practical units (1 idli, 1 cup rice).
- Self-expanding database with minimal API usage.
- Keeps working when the external API is down.
- Free and open technologies; runs on any Windows laptop.

## 12. Limitations

See [KNOWN_LIMITATIONS.md](KNOWN_LIMITATIONS.md). In short: targets are estimates for healthy adults; Indian dish
values are recipe estimates; recommendations are rule-based, not machine learning; single server; no food history,
charts or meal categories in this version.

## 13. Future Enhancements

- Weekly and monthly history with charts; weight tracking.
- Meal categories (breakfast, lunch, dinner) and favourite foods.
- Barcode scanning for packaged foods.
- Fibre, sugar and sodium tracking.
- More Indian foods from licensed datasets (e.g. IFCT, if reuse permission is obtained).
- Mobile app and reminders.
- Learning-based recommendations once enough anonymised usage data exists.

## 14. Conclusion

NutriTrack meets its objectives: it calculates personalised nutrition targets, offers fast and forgiving search
over a large food database, tracks daily intake, recommends suitable foods and grows its database automatically
from a free public-domain source, while following standard security practices. The project shows practical use of
Java, Spring Boot, JDBC, SQL, indexing, caching, concurrency and web development.

## References

1. Mifflin MD, St Jeor ST, et al. "A new predictive equation for resting energy expenditure in healthy individuals."
   *American Journal of Clinical Nutrition*, 1990.
2. World Health Organization – Body Mass Index classification for adults.
3. U.S. Department of Agriculture, Agricultural Research Service. FoodData Central, 2019. fdc.nal.usda.gov.
4. Spring Boot Reference Documentation – https://docs.spring.io/spring-boot/
5. PostgreSQL Documentation – Indexes – https://www.postgresql.org/docs/current/indexes.html
6. Levenshtein VI. "Binary codes capable of correcting deletions, insertions, and reversals." 1966.
