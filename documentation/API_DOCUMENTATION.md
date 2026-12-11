# REST API Documentation

Base URL: `http://localhost:8080`. All bodies are JSON.

**Authentication:** session cookie (`JSESSIONID`) set by `POST /api/login`.
**CSRF:** every POST, PUT and DELETE must send the header returned by `GET /api/csrf`
(`X-CSRF-TOKEN: <token>`). Missing or wrong token → `403`.

**Errors** always have this shape:
```json
{ "success": false, "message": "Readable message for the user" }
```
| Status | Meaning |
|---|---|
| 400 | Invalid input |
| 401 | Not logged in / wrong email or password |
| 403 | Missing or expired CSRF token |
| 404 | Not found (or belongs to another user) |
| 409 | Duplicate email, or profile not completed (`PROFILE_INCOMPLETE`) |
| 422 | Online food data failed validation |
| 429 | Too many login attempts / too many online searches |
| 503 | Database or online search unavailable, or server busy |

---

## Authentication

### GET /api/csrf — public
```json
{ "headerName": "X-CSRF-TOKEN", "token": "j0q5c2d0AMat..." }
```

### POST /api/register — public
```json
{ "name": "Ravi Kumar", "email": "ravi@example.com", "password": "secret12", "confirmPassword": "secret12" }
```
`201` → `{ "success": true, "message": "Registration successful. Please log in." }`
Errors: `400` (invalid name/email, password < 6 characters, passwords differ), `409` (email exists).

### POST /api/login — public
```json
{ "email": "ravi@example.com", "password": "secret12" }
```
`200` → `{ "success": true, "name": "Ravi Kumar", "profileCompleted": false }`
Errors: `401` "Invalid email or password." (same message for unknown email), `429` after 5 failures.

### POST /api/logout — logged in
`200` → `{ "success": true, "message": "Logged out." }`

### GET /api/auth/status — public
```json
{ "loggedIn": true, "name": "Ravi Kumar", "profileCompleted": true }
```

---

## Profile

### GET /api/profile — logged in
### PUT /api/profile — logged in
Request:
```json
{ "name": "Ravi Kumar", "age": 25, "gender": "MALE", "height": 175, "weight": 70,
  "activityLevel": "MODERATELY_ACTIVE", "fitnessGoal": "WEIGHT_LOSS", "dietaryPreference": "VEGETARIAN" }
```
Allowed values: gender `MALE|FEMALE`; activityLevel `SEDENTARY|LIGHTLY_ACTIVE|MODERATELY_ACTIVE|VERY_ACTIVE|EXTRA_ACTIVE`;
fitnessGoal `WEIGHT_LOSS|MAINTAIN|LEAN_BULK|BULK`; dietaryPreference `VEGETARIAN|NON_VEGETARIAN|EGGETARIAN|VEGAN`.
Ranges: age 18–80, height 120–230 cm, weight 30–250 kg.

Response (both):
```json
{ "name": "Ravi Kumar", "email": "ravi@example.com", "age": 25, "gender": "MALE", "height": 175.0, "weight": 70.0,
  "activityLevel": "MODERATELY_ACTIVE", "fitnessGoal": "WEIGHT_LOSS", "dietaryPreference": "VEGETARIAN",
  "bmi": 22.86, "bmiCategory": "Normal weight", "bmr": 1673.75, "tdee": 2594.31,
  "targetCalories": 2194.31, "targetProtein": 112.0, "targetFat": 60.95, "targetCarbs": 299.43,
  "profileCompleted": true, "warning": null }
```

---

## Foods

### GET /api/foods/search?q=idli&page=1&size=10 — logged in
`q`: 2–50 characters. `size`: 1–20 (autocomplete uses 10, full list 20). `page`: 1–5.
```json
{ "results": [
    { "id": 6863, "foodName": "Idli", "category": "Indian - Breakfast", "preparationType": "Steamed",
      "calories": 145.2, "protein": 5.36, "fat": 0.49, "carbohydrates": 29.44,
      "dataQuality": "RECIPE_ESTIMATE", "alsoKnownAs": null } ],
  "correctedQuery": null, "page": 1, "hasMore": false }
```
With a typo (`q=chiken`) → `"correctedQuery": "chicken"`. With an alias (`q=vankaya`) →
`"foodName": "Eggplant, raw", "alsoKnownAs": "Vankaya"`.

### GET /api/foods/{id} — logged in
```json
{ "food": { "id": 6863, "foodName": "Idli", "category": "Indian - Breakfast", "preparationType": "Steamed",
            "dietaryClassification": "VEGAN", "calories": 145.2, "protein": 5.36, "fat": 0.49,
            "carbohydrates": 29.44, "source": "NUTRITRACK_RECIPE", "externalId": "IDLI",
            "dataQuality": "RECIPE_ESTIMATE", "usageCount": 3 },
  "servings": [ { "unitName": "piece", "servingDescription": "1 medium idli", "gramsPerUnit": 40.0,
                  "source": "NutriTrack estimate", "estimate": true } ],
  "aliases": [ "Iddli", "Idly" ],
  "qualityNote": "Nutritional values are approximate and may vary depending on ingredients and preparation." }
```

### GET /api/foods/online?q=dosa — logged in
Searches USDA FoodData Central (Foundation, SR Legacy, Survey/FNDDS). Values per 100 g.
```json
{ "results": [
    { "fdcId": 2708347, "description": "Dosa, plain", "dataType": "Survey (FNDDS)",
      "category": "Pancakes, waffles, French toast", "calories": 210.0, "protein": 5.7, "fat": 4.05,
      "carbohydrates": 37.04, "localFoodId": null } ],
  "message": null }
```
`localFoodId` is set when the food is already in the local database. No results →
`"results": [], "message": "No foods found online for \"...\"."`.
`503` when no API key is configured, USDA is unreachable or the limit is reached.

### POST /api/foods/import — logged in
```json
{ "fdcId": 2708347 }
```
Only the id is accepted. The server fetches and validates the values from USDA, saves the food (once), and returns
the same object as `GET /api/foods/{id}`. Errors: `404` (unknown id), `422` (invalid data), `503`.

---

## Food log

### POST /api/foodlogs — logged in
```json
{ "foodId": 6863, "quantity": 3, "unit": "piece", "requestId": "3b241101-e2bb-4255-8caf-4136c566a962" }
```
`unit`: `g` or a unit from the food's `servings`. `requestId`: 8–64 characters (letters, digits, `-`), new for each
click. Sending the same `requestId` again returns the existing entry instead of adding a second one.
`201`:
```json
{ "id": 1, "foodId": 6863, "foodName": "Idli", "quantity": 3.0, "measurementUnit": "piece",
  "quantityGrams": 120.0, "calories": 174.24, "protein": 6.43, "fat": 0.59, "carbohydrates": 35.33,
  "logDate": "2026-12-11" }
```

### GET /api/foodlogs/today — logged in
Array of today's entries (same shape as above).

### PUT /api/foodlogs/{id} — logged in
```json
{ "quantity": 1, "unit": "cup" }
```
Only today's entries of the logged-in user. Returns the updated entry. Another user's id → `404`.

### DELETE /api/foodlogs/{id} — logged in
`200` → `{ "success": true, "message": "Food entry deleted." }`

---

## Dashboard and recommendations

### GET /api/dashboard — logged in
Everything the dashboard needs in one response:
```json
{ "name": "Ravi Kumar", "fitnessGoal": "WEIGHT_LOSS", "dietaryPreference": "VEGETARIAN",
  "bmi": 22.86, "bmiCategory": "Normal weight", "calorieWarning": null, "date": "2026-12-11",
  "calories":      { "target": 2194.3, "consumed": 379.6, "remaining": 1814.7, "percent": 17 },
  "protein":       { "target": 112.0,  "consumed": 10.7,  "remaining": 101.3,  "percent": 10 },
  "fat":           { "target": 61.0,   "consumed": 1.0,   "remaining": 59.9,   "percent": 2 },
  "carbohydrates": { "target": 299.4,  "consumed": 79.8,  "remaining": 219.6,  "percent": 27 },
  "todayLog": [ ... ],
  "messages": [ "You have about 1815 kcal remaining for today.",
                "You need about 101 g more protein today. Good sources for you: paneer, curd, dal or chickpeas." ],
  "recommendations": [
    { "foodId": 4177, "foodName": "Tofu, raw, firm, prepared with calcium sulfate", "quantity": 175.0, "unit": "g",
      "quantityText": "175 g", "grams": 175.0, "calories": 252.0, "protein": 30.2, "fat": 15.3,
      "carbohydrates": 4.8, "reason": "Good protein source: about 30 g protein for 252 kcal.",
      "dataQuality": "REFERENCE" } ] }
```
Profile not completed → `409` with message `PROFILE_INCOMPLETE`.

### GET /api/recommendations — logged in
```json
{ "messages": [ ... ], "foods": [ ...same objects as "recommendations" above... ] }
```

---

## Health

### GET /api/health — public
```json
{ "status": "UP", "application": "UP", "database": "UP",
  "onlineFoodSearch": { "configured": true, "recentFailure": false } }
```
`503` with `"database": "DOWN"` when PostgreSQL cannot be reached. It never shows passwords, keys or settings,
and does not call the USDA API (it reports failures seen in the last 5 minutes).
