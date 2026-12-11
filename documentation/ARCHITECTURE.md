# Architecture

NutriTrack is a **simple layered monolith**: one Spring Boot application serves both the web pages and the REST API.

## System architecture

```
+---------------------------- Browser -----------------------------+
|  HTML pages  +  style.css  +  JavaScript (Fetch API)             |
|  index / register / login / profile / dashboard / add-food       |
+-------------------------------+----------------------------------+
                                | HTTP (JSON), session cookie, CSRF token
+-------------------------------v----------------------------------+
|                 Spring Boot application (port 8080)              |
|                                                                  |
|  Spring Security  ->  ApiRequestFilter (overload limit)          |
|                                                                  |
|  Controllers   Auth | Profile | Food | FoodLog | Dashboard |     |
|                Health                                            |
|       |                                                          |
|  Services      AuthService, ProfileService, FoodSearchService,   |
|                FoodImportService, ExternalFoodApiService,        |
|                FoodLogService, DashboardService,                 |
|                RecommendationService, CacheService,              |
|                RateLimitService                                  |
|       |                                  |                       |
|  Repositories (JdbcTemplate SQL)    USDA API client (HttpClient) |
|       |                                  |                       |
|  HikariCP connection pool                |                       |
+-------+----------------------------------+-----------------------+
        | JDBC                             | HTTPS (X-Api-Key header)
+-------v--------+               +---------v------------------------+
|  PostgreSQL    |               | USDA FoodData Central API        |
|  nutritrack DB |               | api.nal.usda.gov/fdc/v1          |
+----------------+               +----------------------------------+
```

Layers:
- **Controller** – receives HTTP requests, reads the user id from the session, returns JSON.
- **Service** – business rules, calculations, validation, caching.
- **Repository** – SQL queries with `JdbcTemplate` and `?` parameters.
- **Model / DTO** – Java records that carry data.
- **Util** – pure helper classes (formulas, Levenshtein, normalisation, cache).

## Frontend ↔ backend communication

1. The page loads its HTML, CSS and JS from Spring Boot (`src/main/resources/static`).
2. JavaScript calls `GET /api/csrf` once and keeps the token.
3. Every request uses `fetch()`. POST/PUT/DELETE send the header `X-CSRF-TOKEN`.
4. The browser automatically sends the `JSESSIONID` cookie, so the server knows who is logged in.
5. The server answers with JSON; errors always look like `{"success": false, "message": "..."}`.

## Database connectivity

`spring-boot-starter-jdbc` creates a **HikariCP** pool (max 20 connections) from `spring.datasource.*`.
`JdbcTemplate` borrows a connection for each query and returns it to the pool. No code ever opens a connection by
hand. `@Transactional` groups statements that must succeed together (e.g. add food log + increase usage count).

## Authentication workflow

```
Register:  form -> POST /api/register -> validate -> BCrypt hash -> INSERT users
Login:     form -> POST /api/login -> find user by email -> BCrypt.matches()
                -> store user id in SecurityContext -> change session id -> save in HTTP session
Requests:  JSESSIONID cookie -> Spring Security loads the SecurityContext -> @AuthenticationPrincipal Long userId
Logout:    POST /api/logout -> session invalidated -> cookie deleted
```

## Food search workflow

```
user types "panner"
  -> JavaScript waits 400 ms after the last key press (debounce), cancels the previous request
  -> GET /api/foods/search?q=panner&size=10
  -> normalise ("panner")
  -> 1 exact name        WHERE normalized_name = ?
  -> 2 exact alias       WHERE normalized_alias = ?              -> "Paneer" (alias "Panner")
  -> 3 prefix            WHERE normalized_name LIKE 'panner%'  (B-Tree index, also aliases)
  -> 4 partial           every word LIKE '%word%'
  -> 5 typo correction   only if nothing was found: Levenshtein against known words
  -> results sorted by popularity, common foods, alphabetical
```

## External API (online search) and caching workflow

```
GET /api/foods/online?q=quinoa
  -> USDA key configured?            no  -> "Online search is not set up" (local search still works)
  -> in temporary search cache?      yes -> return cached results (no API call)
  -> in negative cache (no results)? yes -> return "No foods found" (no API call)
  -> request coalescing: is the same search already running?
         yes -> wait (max 15 s) and share its result
         no  -> check rate limits -> call USDA (max 5 at once, 6 s timeout, 1 retry)
                -> store in search cache, or in negative cache if empty
  -> mark results that are already in our database

POST /api/foods/import {fdcId}
  -> already saved (source + external_id)?  yes -> return it (no API call)
  -> fetch details from USDA (coalesced, rate limited) -- no DB transaction is open while waiting
  -> validate values -> check same name + same calories -> INSERT ... ON CONFLICT DO NOTHING
  -> food is now local for every user (automatic database expansion)
```

If USDA fails (no internet, timeout, 401/403, 429, 5xx, invalid JSON), the user sees *"Online food search is
temporarily unavailable. You can continue searching foods in our local database."* Everything else keeps working.

## Recommendation engine workflow

```
GET /api/dashboard (or /api/recommendations)
  -> targets (stored in users) + today's totals (SQL SUM)
  -> remaining = target - consumed
  -> candidate foods: recommendable = TRUE AND diet class allowed AND calories > 0
  -> for each: meal-sized portion -> nutrients -> score
  -> best 5 different foods with a reason
```
Details in [ALGORITHMS.md](ALGORITHMS.md).

## Overload protection

- Tomcat: max 200 worker threads, queue of 100 connections.
- `ApiRequestFilter`: at most 150 API requests processed at once; others wait max 2 s, then get HTTP 503
  "The server is busy. Please try again shortly."
- HikariCP: max 20 database connections, 5 s wait.
- USDA calls: max 5 at once (Semaphore), timeouts, bounded caches (500 entries), bounded waiting.

A single server cannot stay available if the server machine itself fails; see KNOWN_LIMITATIONS.md.
