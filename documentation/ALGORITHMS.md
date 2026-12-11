# Algorithms and Formulas

All formulas are in `util/NutritionCalculator.java`. They are standard estimates for healthy adults.

## 1. BMI (Body Mass Index)

```
BMI = weight (kg) / (height (m) x height (m))
Example: 70 kg, 175 cm -> 70 / (1.75 x 1.75) = 22.86
```

| BMI | Category |
|-----|----------|
| below 18.5 | Underweight |
| 18.5 to below 25 | Normal weight |
| 25 to below 30 | Overweight |
| 30 and above | Obesity range |

BMI is only a general reference. It does not measure body fat (a muscular person can have a high BMI). It is not
used to calculate calories and it does not force a goal.

## 2. BMR (Basal Metabolic Rate) – Mifflin-St Jeor

Energy the body uses at complete rest (kcal/day). Weight in kg, height in cm, age in years.
```
Male:   BMR = 10 x weight + 6.25 x height - 5 x age + 5
Female: BMR = 10 x weight + 6.25 x height - 5 x age - 161
Example (male, 70 kg, 175 cm, 25 years): 700 + 1093.75 - 125 + 5 = 1673.75 kcal
```

## 3. TDEE (Total Daily Energy Expenditure)

```
TDEE = BMR x activity factor
```
| Activity level | Factor | Meaning |
|---|---|---|
| Sedentary | 1.2 | little or no exercise |
| Lightly active | 1.375 | light exercise 1–3 days/week |
| Moderately active | 1.55 | exercise 3–5 days/week |
| Very active | 1.725 | hard exercise 6–7 days/week |
| Extra active | 1.9 | very hard exercise or physical job |

## 4. Daily calorie target

| Goal | Target |
|---|---|
| Weight Loss | TDEE − 400 kcal |
| Maintain | TDEE |
| Lean Bulk | TDEE + 250 kcal |
| Bulk | TDEE + 500 kcal |

Safety rule: the target is never below **1,200 kcal (female)** or **1,500 kcal (male)**. If the formula gives less,
the minimum is used and the user sees a warning to consult a doctor or dietitian. The numbers are project defaults
kept in one place (`NutritionCalculator`) so they are easy to change.

## 5. Macronutrient targets

```
Protein (g) = weight (kg) x factor      factor: Weight Loss 1.6, Maintain 1.2, Lean Bulk 1.8, Bulk 2.0
Fat (g)     = calorie target x 0.25 / 9
Carbs (g)   = (calorie target - protein x 4 - fat x 9) / 4      (never below 0)
```
1 g protein ≈ 4 kcal, 1 g carbohydrate ≈ 4 kcal, 1 g fat ≈ 9 kcal.

Example (70 kg, weight loss, 2,000 kcal): protein 112 g, fat 55.6 g, carbs (2000 − 448 − 500)/4 = 263 g.

These values are calculated when the profile is saved and stored in the `users` table, so the dashboard does not
recalculate them on every visit.

## 6. Nutrition for a quantity

All food values are stored per 100 g.
```
nutrient = nutrient per 100 g x grams / 100
Example: cooked rice 130 kcal/100 g, 200 g -> 260 kcal
```
Other units are converted to grams first, using `food_servings` (e.g. 1 idli = 40 g, 1 cup cooked rice = 158 g).
The server always recalculates from the database; values sent by the browser are never trusted.

## 7. Search normalisation

Lowercase → every character that is not a letter or digit becomes a space → repeated spaces collapsed → trimmed.
`"  Paneer-Tikka "` → `"paneer tikka"`. Maximum 50 characters, minimum 2. `%` and `_` are escaped before `LIKE`.

## 8. B-Tree index and prefix search

A B-Tree index keeps the values of a column sorted in a balanced tree. Finding a value or a range of values takes
about log(n) steps instead of reading every row.

- `idx_food_name` on `foods(food_name)` → alphabetical listing (`ORDER BY food_name`).
- `idx_food_normalized_name` on `foods(normalized_name text_pattern_ops)` → prefix search
  `WHERE normalized_name LIKE 'pan%'` is a range scan: all values from "pan" up to (not including) "pao".
  `text_pattern_ops` is needed in PostgreSQL so that `LIKE 'abc%'` can use the index with any database collation.
- When a new food is inserted, PostgreSQL updates the index automatically. Rows are **not** physically stored in
  alphabetical order; `ORDER BY` guarantees the order of results.

`LIKE '%word%'` (contains) cannot use a B-Tree, so it is only used after the indexed searches.

## 9. Levenshtein distance (typo tolerance)

The smallest number of single-letter insertions, deletions or replacements that turn one word into another.

Dynamic programming: `d[i][j]` = distance between the first `i` letters of A and the first `j` letters of B.
```
d[i][0] = i,  d[0][j] = j
d[i][j] = min( d[i-1][j] + 1,                 (delete)
               d[i][j-1] + 1,                 (insert)
               d[i-1][j-1] + (A[i]==B[j] ? 0 : 1) )  (replace or keep)
```
Our implementation keeps only two rows (memory O(length of B)).

Example "chiken" → "chicken": insert "c" → distance 1.

| Typed | Corrected | Distance |
|---|---|---|
| chiken | chicken | 1 |
| biriyani | biryani | 1 |
| panner | paneer | 1 |
| bannana | banana | 1 |
| chappathi | chapathi | 1 |
| idly | idli | 1 |

Rules to keep it fast and sensible:
- Only runs when exact, alias, prefix and partial search found nothing.
- Compared against a word list (all words in food names and aliases, ~10,000 words) kept in memory, not against
  every food row.
- Only words with the **same first letter** and a **similar length** are compared.
- Allowed distance: 1 for words up to 4 letters, 2 up to 8 letters, 3 for longer words.
- The response includes `correctedQuery`, shown as "Showing results for ...".

## 10. Persistent caching (automatic database expansion)

The local database acts as a permanent cache of USDA data (cache-aside): first look locally; only if missing, ask
USDA; after the user picks a food, store it. The next user finds it locally with no API call. The
`UNIQUE (source, external_id)` constraint plus `INSERT ... ON CONFLICT DO NOTHING` guarantee one row per USDA food,
even if many users import it at the same moment.

## 11. Temporary cache and negative cache

`ExpiringCache` (a `ConcurrentHashMap` with an expiry time per entry and a maximum size):
- Online search results: kept 30 minutes.
- Searches with **no** results (negative cache): kept 10 minutes, so repeated searches for e.g. "xyzfood" do not
  call USDA again. Timeouts, rate-limit answers and server errors are **not** stored as "no results".
- Maximum 500 entries each; when full, expired entries are removed first, then the oldest.

## 12. Cache stampede prevention (request coalescing)

If 1,000 users search for "quinoa" at the same moment and it is not cached, only one request should go to USDA.

`CacheService.runOnce(key, task)`:
1. `inFlight.putIfAbsent(key, myFuture)` – a `ConcurrentHashMap` of running requests.
2. If another request is already running for this key, wait for its `CompletableFuture` (max 15 s) and use its
   result.
3. Otherwise run the task, complete the future (sharing the result or the error), and remove the entry in `finally`.

No extra threads are created; waiting is bounded. A unit test (`CacheTest.identicalRequestsShareOneCall`) starts
50 threads at once and checks the task ran exactly once.

## 13. Rate limiting

- Whole application: max 900 USDA requests per hour (below USDA's 1,000 per hour for a real key).
- Per user: max 10 online requests per minute.
- Max 5 USDA requests at the same time.
- When USDA answers 429, online search pauses for the `Retry-After` time (default 1 hour).
- Login: 5 wrong passwords for an email (or IP address) block further attempts for 15 minutes.

## 14. Recommendation engine (rule-based)

1. Remaining = target − consumed, for calories, protein, fat, carbs (not below 0).
2. If fewer than 80 kcal remain, no foods are suggested.
3. Gap ratio for each nutrient = remaining / target (0 = done, 1 = nothing eaten). Focus on protein if its gap is at
   least as large as the carbohydrate gap.
4. Candidates from the database: ready-to-eat foods (`recommendable = TRUE`) whose dietary class is allowed:
   Vegan → VEGAN; Vegetarian → + VEGETARIAN; Eggetarian → + EGG; Non-vegetarian → + NON_VEG.
5. Portion for each food (one meal-sized portion):
   - portion calories = min(remaining, max(150, min(40% of remaining, 450)))
   - portion goals = the same share of each remaining nutrient (protein gets double weight, max 30 g)
   - grams = portion protein goal / protein per gram (protein focus), else portion calories / calories per gram
   - limits: max 250 g, never more than the portion calories, whole pieces (1–4) when a piece size exists
6. Score:
   ```
   coverage   = weighted average of min(provided / portion goal, 1) for protein, carbs, fat (weights = gap ratios)
   efficiency = protein gap x min(protein per 100 kcal / 10, 1) x 0.3
   popularity = log10(1 + usage count) x 0.05
   penalty    = 0.2 if fat > 1.5 x portion fat goal, + 0.1 if carbs > 1.5 x portion carb goal
   score      = (coverage + efficiency + popularity - penalty) x 0.97 for recipe estimates (1.0 otherwise)
   ```
   Protein efficiency = protein per 100 g / calories per 100 g x 100 (grams of protein per 100 kcal).
   Foods with 0 calories are excluded in SQL, so there is no division by zero.
7. Sort by score, pick the top 5 with different first words (not two "chicken" dishes).
8. Reason text, e.g. *"Good protein source: about 30 g protein for 252 kcal."*

Example from the project document: 25 g protein needed, cooked chicken breast has 31 g/100 g →
25 / 31 x 100 ≈ 81 g → about 132 kcal.

Recommendations are optional suggestions; nothing is added without the user confirming the quantity.

## 15. Nutrition analysis messages

Simple rules on the dashboard, for example:
- calories left: "You have about 600 kcal remaining for today."
- protein: "You need about 25 g more protein today. Good sources for you: paneer, curd, dal or chickpeas."
- target exceeded (neutral wording, never "skip meals"): "Calorie target exceeded by about 150 kcal. That is okay
  once in a while..."; for weight loss also "Tip for future meals: a 50 g smaller portion of Rice saves about 65 kcal."
- close to all targets: "Good progress!"
