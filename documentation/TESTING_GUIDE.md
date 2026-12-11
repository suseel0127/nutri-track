# Testing Guide

## 1. Automated unit tests (JUnit 5)

```powershell
mvn test
```
They do not need the database or internet.

| Test class | What it checks |
|---|---|
| `NutritionCalculatorTest` (10 tests) | BMI example 22.86, BMI categories at the boundaries, BMR male/female, TDEE, calorie target for every goal, safety minimum, protein/fat/carb targets, carbs never negative, quantity calculation, percentage with zero target |
| `SearchAlgorithmTest` (5 tests) | Levenshtein distances, all six typo examples within the allowed distance, allowed distance by word length, search normalisation, LIKE escaping |
| `CacheTest` (4 tests) | Cache expiry, cache size limit, negative cache, request coalescing: 50 simultaneous requests run the task once |

**Result when this project was prepared: 19 tests, 0 failures** (Windows 11, JDK 27, Maven 3.10).

Integration tests that need a running PostgreSQL were done by hand through the API (section 2), not as JUnit tests.

## 2. API / functional tests (performed)

These were run against the real application and PostgreSQL 18 with `curl`, and in the browser. Observed results:

| # | Test | Expected | Observed |
|---|---|---|---|
| 1 | Register new user | 201, success message | ✔ |
| 2 | Register same email (different case) | 409 "already exists" | ✔ |
| 3 | Password of 3 characters | 400 "at least 6 characters" | ✔ |
| 4 | Login without CSRF token | 403 | ✔ |
| 5 | Wrong password | 401 "Invalid email or password." | ✔ |
| 6 | Dashboard before login | 401 | ✔ |
| 7 | Login | 200, profileCompleted false | ✔ |
| 8 | Dashboard before profile | 409 PROFILE_INCOMPLETE → page redirects to profile | ✔ |
| 9 | Save profile (25 y, male, 175 cm, 70 kg, moderate, weight loss) | BMI 22.86, BMR 1673.75, TDEE 2594.31, target 2194.31 kcal, protein 112 g | ✔ |
| 10 | Age 12 | 400 | ✔ |
| 11 | Small sedentary woman, weight loss | target raised to 1,200 kcal with warning | ✔ |
| 12 | Search "idli", "egg", "pa" | relevant foods, exact/alias first | ✔ |
| 13 | Alias "brinjal", "vankaya" | Eggplant, raw + Vankaya Curry | ✔ |
| 14 | Typos "chiken", "bannana", "chappathi", "panner" | chicken, banana, chapati, paneer | ✔ |
| 15 | Add 3 idli (pieces) | 120 g, 174 kcal | ✔ |
| 16 | Same requestId sent twice | one entry only | ✔ |
| 17 | Unit not available (tsp for rice) | 400 | ✔ |
| 18 | Edit rice 300 g → 1 cup | 158 g, 205 kcal | ✔ |
| 19 | Dashboard totals after changes | sum of entries | ✔ |
| 20 | Second user edits/deletes first user's entry | 404 | ✔ |
| 21 | Logout, then dashboard | 401 | ✔ |
| 22 | Recommendations for vegetarian / vegan / eggetarian / non-vegetarian | only allowed foods; portions ≤ 450 kcal | ✔ |
| 23 | Online search "dosa" (DEMO_KEY) | USDA results | ✔ (2.4 s) |
| 24 | Two simultaneous imports of the same USDA food | same id, one row | ✔ |
| 25 | Same online search again | served from cache, marked "already in database" | ✔ (0.15 s) |
| 26 | Online search with no results, twice | second answer from negative cache | ✔ |
| 27 | Import unknown fdcId | 404 | ✔ |
| 28 | Health endpoint | UP / UP | ✔ |
| 29 | Browser: login → dashboard → add food with typo search | pages work, no console errors | ✔ |

## 3. Manual test checklist (for your demo)

Registration and login
- [ ] Empty name, invalid email, short password, passwords not matching → messages shown
- [ ] 5 wrong passwords → "Too many failed login attempts"
- [ ] Logged-out user opening dashboard.html → sent to login page

Profile
- [ ] Out-of-range height/weight rejected
- [ ] Changing weight or goal changes targets on the dashboard

Food search and log
- [ ] Suggestions appear only after 2 letters and a short pause
- [ ] "Show all results" with Next/Previous pages
- [ ] Units: pieces for idli/egg/banana, cup for rice, ml for milk
- [ ] Preview matches the saved entry
- [ ] Clicking Add Food quickly several times while the network is slow adds once per click
      (the button is disabled during saving)
- [ ] Edit and delete update all totals and progress bars
- [ ] Next day (change the system date or wait) → empty log

Online search
- [ ] Without `USDA_API_KEY` → clear message, local search still works
- [ ] Disconnect internet → "temporarily unavailable" message, rest of the app works
- [ ] Imported food appears in local search for a second user

Recommendations
- [ ] Change diet to Vegetarian → no meat, fish or eggs
- [ ] Add a recommended food → quantity can be changed before confirming
- [ ] After reaching the calorie target → no more suggestions, neutral message

Responsive
- [ ] Phone width (e.g. browser developer tools, 375 px): forms in one column, tables scroll

## 4. Load testing (Apache JMeter)

The test plan is in `load-testing/nutritrack-load-test.jmx`; see `load-testing/README.md`.
**It has not been run yet.** Suggested levels: 1, 10, 100, 500, 1,000 users and a controlled stress test above
1,000. Record your own hardware and results; do not report targets as measured results.

Performance targets (objectives, not measured):
- 95% of local searches under 500 ms, 95% of dashboard requests under 1 s
- under 1% failed requests at the target workload
- no duplicate foods or duplicate log entries
