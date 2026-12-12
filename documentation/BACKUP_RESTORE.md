# Database Backup and Restore (PostgreSQL)

The tools `pg_dump` and `pg_restore` are in the PostgreSQL `bin` folder
(e.g. `C:\Program Files\PostgreSQL\18\bin`). Each command asks for the `postgres` password.

## Backup

```powershell
New-Item -ItemType Directory -Force backups
pg_dump -U postgres -h localhost -F c -f "backups\nutritrack_$(Get-Date -Format yyyy-MM-dd).dump" nutritrack
```
- `-F c` = PostgreSQL custom format (compressed, can be restored selectively).
- The file is created in the `backups` folder of the project (this folder is in `.gitignore`).

Plain SQL backup (readable text):
```powershell
pg_dump -U postgres -h localhost -f backups\nutritrack.sql nutritrack
```

## Restore

Into an empty database:
```powershell
psql -U postgres -h localhost -c "DROP DATABASE IF EXISTS nutritrack;"
psql -U postgres -h localhost -c "CREATE DATABASE nutritrack WITH ENCODING 'UTF8' TEMPLATE template0;"
pg_restore -U postgres -h localhost -d nutritrack "backups\nutritrack_2026-12-11.dump"
```
Stop the application before dropping the database. From a plain SQL file: `psql -U postgres -d nutritrack -f backups\nutritrack.sql`.

## Backing up only the food database (including foods added online)

The food tables contain no personal data, so they can be shared:
```powershell
pg_dump -U postgres -h localhost -F c -t foods -t food_aliases -t food_servings -f backups\foods_only.dump nutritrack
```
Restore them into another NutriTrack database (after `schema.sql`):
```powershell
pg_restore -U postgres -h localhost -d nutritrack --data-only backups\foods_only.dump
```
Alternatively, export only the foods that users imported:
```sql
\copy (SELECT * FROM foods WHERE data_quality = 'EXTERNAL_API') TO 'backups/imported_foods.csv' CSV HEADER
```

## Recommended procedure

1. Back up before every update of the application or schema, and regularly (e.g. daily) if real users use it.
2. Keep several old copies (e.g. last 7 days).
3. Test a restore into a separate database now and then.
4. **Backups with the `users` and `food_logs` tables contain personal health information.** Keep them private,
   do not upload them to public places, and never include them in the project ZIP.
