# Deploying StudyFlow online

The app is one Spring Boot JAR that serves the website **and** the API,
so deployment is: **one web service + one MySQL database**.

> ⚠️ Never put real passwords in Git or in this repo. Set them only in
> your hosting dashboard / `.env` file (which is git-ignored).

## Option 1 — Docker Compose (your own computer or a VPS)

```bash
cp .env.example .env     # then edit .env: DB_PASSWORD + JWT_SECRET
docker compose up --build
# open http://localhost:8080
```

This starts MySQL 8 (with `database/schema.sql` applied on first boot)
and the app, wired together with environment variables.

## Option 2 — Render (free tier) + hosted MySQL

1. Create a free MySQL-compatible database. Recommended:
   **TiDB Cloud Starter** (free, MySQL-compatible, 5 GiB) at
   https://tidbcloud.com — create a cluster, then note its host, port
   (usually 4000), database name, username and password.
   TiDB requires TLS, so use this JDBC URL shape:
   `jdbc:mysql://<host>:4000/<database>?useSSL=true&requireSSL=true&serverTimezone=UTC`
   (Aiven's free MySQL plan was discontinued in December 2026, so it
   is no longer recommended.)
2. Push this project to a GitHub repository (`.env` stays out — it is
   in `.gitignore`).
3. On https://render.com → **New → Web Service** → connect the repo.
   Render detects the `Dockerfile` automatically
   (or use the included `render.yaml` blueprint).
4. In the service's **Environment** tab, set:
   - `DB_URL` = `jdbc:mysql://<host>:<port>/<database>?useSSL=true&serverTimezone=UTC`
   - `DB_USERNAME` = your database user
   - `DB_PASSWORD` = your database password
   - `JWT_SECRET` = a long random value (32+ characters)
   - `PORT` = `8080`
5. Deploy. Render checks `GET /actuator/health`; when it returns
   `{"status":"UP"}`, your site is live at the Render URL.

## Option 3 — Railway

1. **New Project → Deploy from GitHub repo** (Dockerfile is detected).
2. **Add a MySQL database** service to the same project.
3. In the app service variables, reference the MySQL service values:
   `DB_URL=jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC`,
   `DB_USERNAME=${{MySQL.MYSQLUSER}}`, `DB_PASSWORD=${{MySQL.MYSQLPASSWORD}}`,
   plus your own `JWT_SECRET`.
4. Generate a public domain for the app service and open it.

## Production checklist

- [ ] `JWT_SECRET` is long, random, and only in the host dashboard
- [ ] Database password is strong and unique
- [ ] `JPA_DDL_AUTO=validate` after the first successful deploy
      (tables then only change when you run SQL yourself)
- [ ] Health check path is `/actuator/health`
- [ ] You registered your account on the live site and tested
      add / complete / delete + logout / login
- [ ] Database backups enabled on your MySQL host

## Local vs production

| | Local (run.bat) | Production |
|---|---|---|
| Database | MySQL on localhost:3306 | Hosted MySQL |
| Secrets | Typed in / env vars | Host dashboard env vars |
| URL | http://localhost:8080 | https://your-app.example.com |
| Tables | Auto-created (`update`) | Auto-created first deploy, then `validate` |
