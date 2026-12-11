# Setup Guide (Windows + VS Code)

## 1. Install Java (JDK 17 or newer)

1. Download a JDK (17, 21 or newer) from https://adoptium.net or https://www.oracle.com/java/.
2. Run the installer. Tick "Set JAVA_HOME" if the installer offers it.
3. Check in a new PowerShell window:
   ```powershell
   java -version
   ```
   You should see version 17 or higher.

If `java` is not found: Windows Search → "Environment Variables" → add `JAVA_HOME` = JDK folder, and add
`%JAVA_HOME%\bin` to `Path`.

## 2. Install Maven

1. Download the binary zip from https://maven.apache.org/download.cgi and extract it, e.g. to
   `C:\Program Files\apache-maven`.
2. Add its `bin` folder to `Path`.
3. Check:
   ```powershell
   mvn -version
   ```

## 3. Install PostgreSQL

1. Download the Windows installer from https://www.postgresql.org/download/windows/.
2. During installation, choose a password for the `postgres` user and remember it. Keep port 5432.
3. pgAdmin (a graphical tool) is installed with it. You can use pgAdmin or `psql` (command line).
4. `psql.exe` is in `C:\Program Files\PostgreSQL\<version>\bin`. Adding that folder to `Path` is optional.

## 4. VS Code

Install VS Code from https://code.visualstudio.com and these extensions:
- **Extension Pack for Java** (Microsoft)
- **Spring Boot Extension Pack** (VMware) – optional, gives a Spring Boot dashboard

Open the project: File → Open Folder → select the extracted `NutriTrack` folder.

## 5. Configure your settings

Copy `local.properties.example` to `local.properties` (same folder) and edit it:

```properties
DB_USERNAME=postgres
DB_PASSWORD=your_postgres_password
USDA_API_KEY=
```

`local.properties` is listed in `.gitignore`, so your password is never committed.

### USDA API key (optional)

- Without a key, everything works except "Search more foods online".
- `DEMO_KEY` works for quick tests (USDA allows 30 requests per hour, 50 per day).
- For a real key (1,000 requests per hour, free): sign up at https://fdc.nal.usda.gov/api-key-signup and paste the
  key into `USDA_API_KEY`. Never put the key in HTML, JavaScript or a public repository; USDA deactivates keys
  that are published.

## 6. Create the database and load the food data

From the project folder in PowerShell:

```powershell
powershell -ExecutionPolicy Bypass -File database\setup.ps1
```

If psql is not on your PATH:

```powershell
powershell -ExecutionPolicy Bypass -File database\setup.ps1 -PsqlPath "C:\Program Files\PostgreSQL\18\bin\psql.exe"
```

It asks for your PostgreSQL password, then:
1. creates the `nutritrack` database (`create_database.sql`)
2. creates the tables (`schema.sql`) and indexes (`indexes.sql`)
3. loads the foods (`food_data.sql`), alternative names (`food_aliases.sql`) and serving sizes (`food_servings.sql`)

It ends with `Done. Foods in database: 6909`. Running it again is safe.

**Manual alternative** (pgAdmin Query Tool or psql), in this order:
```powershell
psql -U postgres -f database/create_database.sql
psql -U postgres -d nutritrack -f database/schema.sql
psql -U postgres -d nutritrack -f database/indexes.sql
psql -U postgres -d nutritrack -f database/food_data.sql
psql -U postgres -d nutritrack -f database/food_aliases.sql
psql -U postgres -d nutritrack -f database/food_servings.sql
```

## 7. Build and run

```powershell
mvn clean install
mvn spring-boot:run
```

`mvn clean install` downloads the dependencies (first time only, needs internet) and runs the tests.
When you see `Started NutriTrackApplication`, open **http://localhost:8080**.

In VS Code you can also open `NutriTrackApplication.java` and click **Run** above the `main` method
(the project folder must be the working directory so `local.properties` is found).

To stop: press `Ctrl + C` in the terminal. To restart: run `mvn spring-boot:run` again. Data stays in PostgreSQL.

## 8. First test

1. Click **Create an account**, register with a name, email and password (6+ characters).
2. Log in. You are sent to **Set up your profile**.
3. Fill in the profile and save. Your BMI, BMR, TDEE and targets are shown.
4. Go to **Add Food**, type `idli`, choose it, keep "1 piece" or change it, click **Add Food**.
5. Open the **Dashboard**: totals, progress bars, analysis and recommendations update.

## 9. Troubleshooting

| Problem | Fix |
|---------|-----|
| `password authentication failed for user "postgres"` | Wrong `DB_PASSWORD` in `local.properties`. |
| `database "nutritrack" does not exist` | Run `database\setup.ps1`. |
| `Connection refused` on port 5432 | PostgreSQL service is not running: Windows Services → start `postgresql-x64-<version>`. |
| `Port 8080 was already in use` | Another program uses 8080. Stop it, or add `server.port=8081` to `local.properties`. |
| `'mvn' is not recognized` | Maven `bin` folder is not on `Path`; open a new terminal after changing it. |
| `release version 17 not supported` | Your JDK is older than 17. Install JDK 17+. |
| Dashboard says "database is not available" | PostgreSQL stopped, or wrong settings. Check `/api/health`. |
| "Online food search is not set up" | No `USDA_API_KEY`. Local search still works. |
| "Online food search limit reached" | USDA hourly limit reached (very low with `DEMO_KEY`). Wait or use your own key. |
| Page looks old after changing CSS/JS | Browser cache: press `Ctrl + F5`. |
| Script blocked: "running scripts is disabled" | Use the `-ExecutionPolicy Bypass` form shown above. |

Health check: http://localhost:8080/api/health shows whether the application and database are up.
