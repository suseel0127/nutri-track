# Viva and Interview Questions with Answers

## Project overview

**1. What is NutriTrack?**
A web application that calculates a person's daily calorie and macronutrient needs, lets them log the food they eat,
shows their progress and suggests foods for the rest of the day.

**2. Why is it called "AI powered"?**
It makes automatic, personalised decisions: rule-based recommendations of foods and portion sizes, typo-tolerant
search (Levenshtein distance) and a food database that expands itself from an online source. It does not use a
trained machine-learning model; that is a future enhancement.

**3. What technologies did you use and why?**
HTML/CSS/JavaScript (simple, no build step), Java Spring Boot (REST APIs with embedded Tomcat), Spring JDBC
(plain SQL that is easy to explain), Spring Security (sessions, CSRF, BCrypt), PostgreSQL (reliable relational
database with B-Tree indexes), USDA FoodData Central (free public-domain nutrition data), JUnit and JMeter.

**4. Why PostgreSQL instead of MySQL?**
It was a project decision. Both are relational databases with similar SQL. PostgreSQL gives `ON CONFLICT`,
`RETURNING`, `text_pattern_ops` indexes for prefix search, and is free with no licensing concerns. The code uses plain
JDBC, so changing databases mainly means changing the driver and a few DDL details.

**5. Explain the architecture.**
Layered monolith: browser → controllers (REST) → services (business logic) → repositories (SQL with JdbcTemplate)
→ PostgreSQL. A separate client calls the USDA API. See ARCHITECTURE.md.

## Formulas

**6. How is BMI calculated?** weight (kg) ÷ height (m)². 70 kg, 1.75 m → 22.86.

**7. What is BMR? Which formula?** Energy used at rest. Mifflin-St Jeor: 10w + 6.25h − 5a + 5 (male), −161 (female).

**8. What is TDEE?** BMR × activity factor (1.2 to 1.9). It is the estimated calories burned per day.

**9. How do you set the calorie target?** TDEE − 400 for weight loss, TDEE for maintenance, +250 lean bulk, +500 bulk,
never below 1,200 (female) / 1,500 (male).

**10. How are macros calculated?** Protein = weight × 1.2–2.0 g depending on goal; fat = 25% of calories ÷ 9;
carbohydrates = remaining calories ÷ 4.

**11. Why are targets stored in the database?** So the dashboard does not recalculate them on every request; they
are recalculated only when the profile changes.

## Database

**12. What tables are there?** users, foods, food_aliases, food_servings, food_logs.

**13. Why are nutrition values stored per 100 g?** One standard base makes every quantity a simple multiplication
and matches the USDA data.

**14. Why does food_logs copy the food name and values?** So past entries never change if a food is edited or deleted
(snapshot). `food_id` uses `ON DELETE SET NULL`.

**15. What is a B-Tree index?** A balanced tree that keeps values sorted, so a search or a range takes about log(n)
steps instead of scanning every row.

**16. How does prefix search use the index?** `LIKE 'pan%'` is a range from "pan" to "pao". With `text_pattern_ops`
PostgreSQL can use the B-Tree for this. `LIKE '%pan%'` cannot use it.

**17. Are rows stored alphabetically?** No. The index is ordered; the table is not. `ORDER BY` gives sorted results.

**18. How do you prevent duplicate foods from the API?** `UNIQUE (source, external_id)` and
`INSERT ... ON CONFLICT DO NOTHING`. Two simultaneous imports return the same row.

**19. How do you prevent a double click adding food twice?** The browser sends a new random `requestId` per click;
`UNIQUE (user_id, request_id)` makes a repeated request return the existing entry. The button is also disabled
while saving.

**20. What is a transaction? Where do you use one?** A group of statements that all succeed or all fail. Adding a
food log and increasing the food's usage count are done in one `@Transactional` method.

**21. What is connection pooling?** Reusing open database connections instead of opening one per request. HikariCP
keeps up to 20 connections.

## Search

**22. Explain the search order.** Exact name → exact alternative name → prefix → all words partial → typo correction.

**23. What is Levenshtein distance?** The minimum number of insertions, deletions and replacements to change one word
into another, calculated with dynamic programming. "chiken" → "chicken" = 1.

**24. Isn't comparing with every food slow?** It runs only when nothing else matched, compares against an in-memory
word list (~10,000 words), only words with the same first letter and similar length, with a maximum distance of 1–3.

**25. What is debouncing?** The browser waits 400 ms after the last key press before searching, so typing "chicken"
sends one request instead of seven. Old requests are cancelled with `AbortController`.

**26. How do Hindi/Telugu names work?** The `food_aliases` table maps names like "baingan" or "vankaya" to the food
"Eggplant". Search checks aliases too.

## External API and caching

**27. Which external API do you use?** USDA FoodData Central: free, public domain (CC0), up to 1,000 requests per hour
with a key.

**28. What is automatic database expansion?** When a user imports a food from USDA, it is saved locally. Next time
anyone searches for it, it is found locally without calling the API.

**29. What is a negative cache?** Remembering that a search returned nothing (for 10 minutes), so repeated searches
for a non-existent food do not call the API again.

**30. What is a cache stampede and how do you prevent it?** Many users requesting the same uncached item at the same
time, all calling the API. Request coalescing: a `ConcurrentHashMap` of `CompletableFuture`s, so only the first request
calls the API and the rest wait for its result.

**31. What happens if the USDA API is down?** The user sees "Online food search is temporarily unavailable"; local
search and everything else keeps working. Errors are not stored as "no results".

**32. Where is the API key stored?** In `local.properties` on the server, sent in the `X-Api-Key` header. Never in the
browser, JavaScript or git.

**33. How do you rate limit?** Counters per hour (whole app) and per minute (per user), a Semaphore for at most 5
concurrent USDA calls, and respecting HTTP 429 `Retry-After`.

## Security

**34. How are passwords stored?** BCrypt hash with a random salt. Plain passwords are never stored or logged.

**35. Why BCrypt and not SHA-256?** BCrypt is deliberately slow and salted, making brute-force and rainbow-table attacks
impractical. SHA-256 is fast, which helps attackers.

**36. How does login work?** Spring Security checks the BCrypt hash, stores the user id in the session, and changes the
session id to prevent session fixation.

**37. What is CSRF and how do you prevent it?** A malicious site making the browser send a request with the user's
cookie. Every POST/PUT/DELETE must include a secret token that other sites cannot read. Cookies are also SameSite=Strict.

**38. How do you prevent SQL injection?** All SQL uses `?` parameters with JdbcTemplate; user input is never joined
into SQL text.

**39. How do you prevent XSS?** JavaScript inserts user data with `textContent`, never `innerHTML`.

**40. Can a user see another user's food log?** No. The user id comes from the session, and every query includes
`WHERE user_id = ?`. Another user's entry id returns 404.

**41. What about brute-force login?** After 5 wrong passwords for an email or IP address, login is blocked for 15 minutes.
Unknown emails take the same time as wrong passwords (dummy hash check), so attackers cannot discover registered emails.

## Recommendations

**42. How does the recommendation engine work?** It calculates remaining calories and nutrients, takes ready-to-eat
foods allowed by the diet, works out a meal-sized portion for each, scores how well it fills the remaining needs
(protein weighted more), penalises too much fat or carbohydrate, and shows the top 5 with a reason.

**43. How do you respect vegetarian/vegan diets?** Each food has a dietary classification. Vegans see only VEGAN foods,
vegetarians VEGAN + VEGETARIAN, eggetarians also EGG. Foods marked UNKNOWN are never recommended to them.

**44. Why limit portion size?** Without limits, the engine suggested unrealistic amounts (e.g. 10 pooris). Portions
are limited to about one meal: at most 450 kcal, 250 g and 4 pieces.

## Performance and testing

**45. Can it handle 1,000 users?** It is designed for it: connection pool, indexes, caching, overload limit returning
503 instead of hanging. A JMeter test plan is provided but has not been run yet, so no number is claimed.

**46. What tests did you write?** 19 JUnit tests for formulas, Levenshtein, normalisation, cache expiry, cache limit and
request coalescing; plus manual API and browser tests.

**47. What happens when the database is down?** API requests return 503 "The database is not available"; `/api/health`
shows `database: DOWN`.

## Limitations and future work

**48. Main limitations?** Estimates only for healthy adults; Indian dishes are recipe estimates; rule-based
recommendations; single server; only today's log is shown.

**49. Future enhancements?** History and charts, meal categories, barcode scanning, more nutrients, mobile app,
machine-learning recommendations.

**50. What did you learn?** Designing REST APIs, SQL and indexing, password security, caching and concurrency,
integrating external APIs safely, and documenting data sources honestly.
