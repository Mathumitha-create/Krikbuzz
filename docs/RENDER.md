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

Set these in Render's environment settings. The local root `.env` is not copied into the image. Do not set `SPRING_PROFILES_ACTIVE=local` in production, because that selects H2.

| Variable | Required configuration |
| --- | --- |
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
python3 tests/build/check_render_port.py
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
