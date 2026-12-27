# Render backend deployment

## Maven failure and fix

The reported HTTP 429 is a temporary repository transfer failure, before compilation. Spring Boot **3.5.16 is valid** and stays unchanged. On 27 December 2026, Maven Central and Google's Central mirror both returned HTTP 200 for the exact parent POM, with identical SHA-256 `d00e26b8f354697f9f134822af44c8cc79b5f7b553f8bb1043220bbdc11462c2`. Its version is inherited from `spring-boot-dependencies:3.5.16`.

The Docker builder uses Maven 3.9.11 and Java 21, with one `package` build instead of `dependency:go-offline`. BuildKit caches `/root/.m2` when the builder retains cache; a cold build also works. Runtime remains Java 21 under a non-root user.

`backend/.mvn/settings.xml` maps only `central` (dependencies and plugins) to Google's HTTPS Maven Central mirror. It has no credentials and does not redirect other repositories. This avoids the original throttled endpoint; public mirror availability is not guaranteed.

`backend/.mvn/package-with-retry.sh` limits parallel downloads to two. Native Maven HTTP handling retries 429/502/503/504 and honors `Retry-After`, capping individual waits at 30 seconds. If Maven still encounters a recognized temporary transfer failure, the wrapper retries up to four total build attempts with 10/20/40-second backoff. `--update-snapshots` rechecks cached resolution failures. Compilation/test failures and artifact 404s fail without outer retries; exhausted retries preserve Maven's failure status.

## Existing Render service settings

No `render.yaml` or project Maven configuration existed before this fix. Configure the existing Docker web service as follows; this change does not create services or change the Render account:

- **Root Directory:** `backend`
- **Dockerfile Path:** `./Dockerfile`
- **Docker Build Context Directory:** `.`
- **Docker Command:** empty, to use the image entrypoint
- **Health Check Path:** `/api/health`

Docker paths are relative to the root directory. Alternatively, without a Root Directory, use `backend/Dockerfile` and `backend` as Dockerfile and build context. Do not use the repository root as build context with this backend Dockerfile's relative COPY paths. BuildKit is required for the cache mount.

Use an always-running instance: a sleeping service cannot keep `demo` running without visitors. Live Render service settings and the next deployment still require verification through connected Render tools or the dashboard.

## Runtime environment

Set these in Render's environment settings. The local root `.env` is not copied into the image. Set `SPRING_PROFILES_ACTIVE=prod` in production. Do not select `local` or `test` on Render.

| Variable | Required configuration |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `prod` (PostgreSQL; H2 is excluded from the default production jar). |
| `PORT` | Provided by Render; Spring Boot binds `0.0.0.0:${PORT:8080}`. |
| `DATABASE_URL` | PostgreSQL JDBC URL, `jdbc:postgresql://<internal-host>:5432/<database>`, with provider-required TLS options. Render's `postgres://` URI must be converted to JDBC format. |
| `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Managed database credentials. |
| `REDIS_URL` | Managed Redis URL, with credentials and TLS when required; never localhost on Render. |
| `REDIS_ENABLED` | `true` for Redis rate limiting and pub/sub. |
| `JWT_SECRET` | Random secret of at least 32 characters. |
| `FRONTEND_URL` | Exact public HTTPS frontend origin; comma-separated for multiple origins. |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Optional initial administrator. Password needs at least 12 characters, at most 72 UTF-8 bytes, upper/lowercase, a number and a symbol. |
| `GOOGLE_CLIENT_ID` | Google Web OAuth client ID; authorize the deployed frontend origin in Google Cloud. |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | Valid credentials/model with available quota. |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | All three required for wicket push notifications. |
| `SIMULATOR_ENABLED`, `SIMULATOR_INTERVAL_MS` | `true`, `3000`. |

Flyway migrations run on startup. Feature logic for auth, PostgreSQL, Redis, WebSockets, Gemini and the simulator is unchanged. Keep existing feature variables in Render; never embed keys in Maven settings or Docker build arguments.

For a separately hosted frontend, build it with public HTTPS API and WSS backend URLs. These are frontend build settings, not backend secrets. The edge proxy must support WebSocket upgrades.

## Verify and deploy

With Maven 3.9.11+ and Java 21, from `backend`:

```sh
sh .mvn/package-with-retry.sh verify
```

This runs tests with the same mirror and transfer settings as Docker. With no explicit goals the wrapper runs `package -DskipTests`; tests must be run separately before deploying.

From the repository root on a Docker host:

```sh
python3 tests/build/test_maven_retry.py
docker build --progress=plain -t krikbuzz-backend:render ./backend
```

Commit/push, then redeploy the existing service. If Render still uses the old failing layer/settings, use **Clear build cache & deploy** once. Verify health, migrations, sequence progression, authorized origins and WebSocket replay at the deployed URL. Database/Redis connectivity, AI quota and Google/push setup are separate runtime requirements.

References: [Render Docker setup](https://render.com/docs/docker), [port binding](https://render.com/docs/web-services#port-binding), [Maven mirrors](https://maven.apache.org/guides/mini/guide-mirror-settings.html), [Maven Resolver 1.9 retry configuration](https://maven.apache.org/resolver-archives/resolver-1.9.24/configuration.html).

## Executed checks — 27 December 2026

- Exact Spring Boot parent POM returned HTTP 200 from Central and the configured mirror; contents matched.
- Checksum-verified Apache Maven 3.9.11 / Java 21 `verify` with an initially empty `/tmp` Maven repository passed through the mirror: **19 tests, no failures/errors/skips**, executable jar packaged.
- **4 build retry tests passed**, covering 429 recovery, bounded repeated failure, compilation failure and missing-artifact 404 handling.
- Packaged-jar dynamic `PORT` check passed with an isolated H2 database: health returned `{"status":"ok"}` and the simulator sequence advanced **0 → 2**. This checks port binding and startup, not production PostgreSQL/Redis connectivity.
- Maven Docker image tag returned HTTP 200 from Docker Hub and advertises Linux amd64 support.
- Shell syntax, Maven settings XML and Git whitespace checks passed.
- Docker CLI/daemon are unavailable on this machine, so a complete Docker build/run was **not executed**. The live Render configuration was not accessed and a redeployment was not triggered.

## PostgreSQL driver and malformed URL correction

Production explicitly uses `org.postgresql.Driver`. `DATABASE_URL` is substituted **as-is**, with no appended prefix, host or database path. `DATABASE_USERNAME` and `DATABASE_PASSWORD` supply credentials separately. PostgreSQL JDBC and Flyway's PostgreSQL module remain runtime dependencies. Flyway uses Spring Boot's application datasource; no separate Flyway URL, user or password is configured in the repository.

Replace the entire Render `DATABASE_URL` value with exactly this structure, filling in the Hostname and Database fields from your Render Postgres service:

```text
SPRING_PROFILES_ACTIVE=prod
DATABASE_URL=jdbc:postgresql://<render-postgres-host>:5432/<database-name>?sslmode=require
DATABASE_USERNAME=<render-postgres-user>
DATABASE_PASSWORD=<render-postgres-password>
```

Paste the values directly into Render fields, without shell quote characters. Keep one `jdbc:postgresql://` prefix and one host/database path. Do not paste `postgres://user:password@...` or `jdbc:postgresql://postgresql://...`, and do not append `localhost:5432/krikbuzz`. Choose the internal hostname only when the database and backend can communicate over Render's private network. See [Render Postgres connections](https://render.com/docs/postgresql-creating-connecting).

Remove stale overrides from the service and any linked environment group before redeploying: `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_DRIVER_CLASS_NAME`, `SPRING_DATASOURCE_DRIVERCLASSNAME`, `SPRING_DATASOURCE_HIKARI_JDBC_URL`, `SPRING_DATASOURCE_HIKARI_DRIVER_CLASS_NAME`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_FLYWAY_URL`, `SPRING_FLYWAY_DRIVER_CLASS_NAME`, `SPRING_FLYWAY_USER`, `SPRING_FLYWAY_PASSWORD`, and any `SPRING_APPLICATION_JSON` or custom Docker command containing old datasource/Flyway settings. These standard Spring overrides can take precedence over the documented `DATABASE_*` mapping. Never point the production service at H2 or disable migrations to bypass the connection error.

H2 is test-scoped in the default Maven build. The explicit Maven `local` profile adds H2 at runtime, builds into `backend/target/local/`, and selects Spring's `local` profile for `spring-boot:run`. Existing `SPRING_PROFILES_ACTIVE=local` Maven commands activate the Maven profile automatically. For local H2 development:

```sh
# Export your root .env first, then run from the repository root:
SPRING_PROFILES_ACTIVE=local REDIS_ENABLED=false mvn -Plocal -f backend/pom.xml spring-boot:run
```

For a standalone local H2 jar and the isolated port check, run from `backend`:

```sh
sh .mvn/package-with-retry.sh -Plocal -DskipTests package
cd ..
python3 tests/build/check_render_port.py
```

The production jar under `backend/target/` remains separate from local artifacts. Docker uses the default build and the unchanged Java entrypoint, without a local Spring profile or embedded credentials. Redis, JWT, Google login, Gemini, WebSockets and simulation configuration are unchanged.

## PostgreSQL configuration verification — 27 December 2026

- Maven 3.9.11 / Java 21 production `verify` passed **23 tests, zero failures/errors/skips**.
- Regression tests bind Render-style environment variables to an unchanged complete JDBC URL and credentials, select PostgreSQL for `prod`, preserve explicit H2 selection for `local`, and confirm standard Spring environment overrides retain precedence.
- A running Spring test asserts Flyway uses exactly the application `DataSource`; migrations completed successfully on isolated test databases.
- Production executable jar inspected: PostgreSQL JDBC and Flyway PostgreSQL module present, **H2 absent**.
- `SPRING_PROFILES_ACTIVE=local` automatically activated the Maven local build, packaged H2 separately under `target/local`, and preserved the production artifact.
- A real connection to the Render Postgres instance has not been tested from this environment. The malformed URL and stale overrides in the Render service/environment groups must be corrected before redeployment; local configuration changes cannot edit those remote values.

## Google production authentication

The popup/redirect code flow additionally requires backend-only `GOOGLE_CLIENT_SECRET`, the exact `GOOGLE_REDIRECT_URI`, and `GOOGLE_FRONTEND_CALLBACK_URL`. See [Google authentication](GOOGLE_AUTH.md) for the complete Google Cloud, Vercel and Render setup and current production verification blockers. Authentication also requires a working Redis connection when `REDIS_ENABLED=true`.
