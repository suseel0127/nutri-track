# Known Limitations

Written honestly so they can be explained in the report and the viva.

## Nutrition and health

- Targets come from standard formulas (Mifflin-St Jeor, activity factors, fixed goal adjustments). They are
  estimates for **healthy adults aged 18–80**. They are not suitable for children, pregnancy, breastfeeding,
  athletes with special needs or medical diets, and are not medical advice.
- BMI is shown only as a general reference. It does not measure body fat.
- The calorie minimum (1,200 / 1,500 kcal) and the goal adjustments are project defaults, not clinical rules.
- Only calories, protein, fat and carbohydrates are tracked (no fibre, sugar, sodium, vitamins or minerals).

## Food data

- The 47 Indian dishes are **recipe estimates** calculated from USDA ingredients with typical home recipes. Real
  values depend on the recipe, oil and portion. They are marked "estimate" in the app.
- Some approximations are needed (poha ≈ parboiled rice, soya chunks ≈ defatted soy flour, paneer from milk with
  assumed retention). See `database/DATA_SOURCES.md`.
- Ragi, bajra and gongura leaves are not in the starting database.
- Piece and cup sizes vary in real life (a "medium" idli is assumed to be 40 g).
- Dietary classification is assigned by rules and may occasionally be wrong. Foods imported from the online
  search are always `UNKNOWN` and are never recommended for vegetarian, eggetarian or vegan users.
- Hindi and Telugu names are written in English letters only (e.g. "vankaya"), not in Devanagari or Telugu script.

## Features not included (kept out to keep the project simple)

- No history of past days, weekly/monthly charts or weight tracking. Only **today's** entries can be edited or deleted.
- No meal categories (breakfast/lunch/dinner), favourites or custom foods entered by users.
- No password reset, email verification or account deletion screen.
- No admin panel. Foods are managed through SQL scripts.
- Recommendations live in `DashboardController` (`/api/recommendations`) instead of a separate controller.
- The recommendation engine is **rule-based**, not machine learning. "AI powered" refers to automatic,
  personalised decision rules, typo-tolerant search and the self-expanding database.

## Online search

- Depends on the USDA FoodData Central API and an API key. With `DEMO_KEY` the limit is very low (about 30 requests
  per hour). Without internet only local search works.
- Only Foundation, SR Legacy and Survey (FNDDS) foods are offered; packaged branded products are not.
- Rate limits, caches and the login-failure counter are kept in memory. They are reset when the application
  restarts and are not shared between several servers.

## Scalability and availability

- One application server and one database. If the machine or PostgreSQL stops, the application is unavailable.
  High availability (load balancer, several servers, database replication) is out of scope.
- The 1,000-concurrent-user goal is a **design target**. The JMeter test plan is included but **has not been run**;
  no performance numbers are claimed.
- Sessions are stored in server memory, so users are logged out when the server restarts.

## Testing

- 19 JUnit unit tests cover formulas, search algorithms and caching. Database and API behaviour were tested by
  hand (see TESTING_GUIDE.md); there are no automated integration tests.
- Tested on Windows 11 with JDK 27 and PostgreSQL 18, in a Chromium-based browser. Other browsers were not tested.

## Security

- Runs on plain HTTP on localhost. A real deployment needs HTTPS (then also set `server.servlet.session.cookie.secure=true`).
- The database password is stored in `local.properties` in plain text on the developer's machine (excluded from git
  and the ZIP).
