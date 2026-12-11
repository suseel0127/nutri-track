# Load Testing with Apache JMeter

## Install

1. Download Apache JMeter (binary zip) from https://jmeter.apache.org/download_jmeter.cgi and extract it.
2. JMeter needs Java (already installed for this project).
3. Start the GUI with `bin\jmeter.bat`, or use the command line below.

## What the test does

Each virtual user:
1. **Once:** gets a CSRF token, registers its own account (`loadtest<N>@example.com`; 409 if it already exists is
   accepted), logs in with its **own session**, saves a profile.
2. **In a loop:** dashboard → food search (idli / paneer / chiken / rice / brinjal) → add food (new requestId) →
   edit it → recommendations → delete it, with a random **think time of 2–6 seconds** after each request.

Online (USDA) search is not included, so the free API quota is not used. To test online search under load, point
`usda.base-url` to a mock server instead of the real USDA API.

## Run

Start NutriTrack first (`mvn spring-boot:run`), then from this folder:

```powershell
jmeter -n -t nutritrack-load-test.jmx -Jusers=10 -Jrampup=30 -Jloops=10 -l results-10.jtl -e -o report-10
```

| Level | Command parameters | Purpose |
|---|---|---|
| 1 user | `-Jusers=1 -Jrampup=1` | Functional check |
| 10 | `-Jusers=10 -Jrampup=30` | Basic concurrency |
| 100 | `-Jusers=100 -Jrampup=60` | Moderate traffic |
| 500 | `-Jusers=500 -Jrampup=120` | High traffic |
| 1,000 | `-Jusers=1000 -Jrampup=300` | Target workload |
| > 1,000 | e.g. `-Jusers=1500 -Jrampup=300` | Controlled stress test |

`-Jhost` and `-Jport` change the server address (default `localhost:8080`). The HTML report is in `report-<N>/index.html`.

Note: 1,000 users with a 2–6 s think time make roughly 1,000 / ~5 s ≈ 150–200 requests per second, not 1,000.

## What to record

- Response time (average, 90th and 95th percentile) per request type
- Requests per second, error percentage
- CPU and memory of the Java process and PostgreSQL (Task Manager / Resource Monitor)
- Database connections: `SELECT count(*) FROM pg_stat_activity WHERE datname = 'nutritrack';`
- Data consistency after the test:
  ```sql
  SELECT source, external_id, COUNT(*) FROM foods GROUP BY source, external_id HAVING COUNT(*) > 1;  -- must be empty
  SELECT user_id, request_id, COUNT(*) FROM food_logs GROUP BY user_id, request_id HAVING COUNT(*) > 1; -- must be empty
  ```
- Your hardware (CPU, RAM, disk) and software versions

When the server is overloaded it answers HTTP 503 "The server is busy" instead of hanging; count these separately.

## Clean up test users

```sql
DELETE FROM users WHERE email LIKE 'loadtest%@example.com';   -- their food logs are deleted too (CASCADE)
```
