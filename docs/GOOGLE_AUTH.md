# Google authentication: Vercel + Render

## Observed production behavior — 28 December 2026

The existing deployment was checked directly at `https://krikbuzz-flax-two.vercel.app` and `https://krikbuzz-g6gx.onrender.com`:

- The original GIS popup opened successfully in desktop Chromium and reached Google's account sign-in page. The reported browser-specific popup block was not reproduced. The old click path contained no asynchronous call before Google's own button opened its popup, so loss of user activation is not an established root cause.
- The Vercel homepage returned 200, but direct `/login` and `/auth/google/callback` requests returned **404**. SPA rewrites were missing.
- No explicit COOP header was present. Its absence alone does not prove popup blocking, but an explicit compatible policy is now supplied.
- Render exposed the configured public Google client ID and allowed the exact production frontend through CORS. Google Cloud's private configuration cannot be inspected from this environment.
- A production Google login request returned **503 `Rate limiter temporarily unavailable`**, before Google token verification. This is a separate operational blocker: fix the managed Redis URL/authentication/TLS/connectivity on Render.
- Initially Google returned **`redirect_uri_mismatch`** for the new callback. After the user updated settings, the same exact URI reached Google's sign-in page without that error. This confirms callback acceptance, not a completed account login.
- The production deployment did not yet expose the new redirect endpoints/configuration at inspection time.

These observations do not certify a successful real Google account login. Local automated tests simulate the provider where stated. Production acceptance requires deploying these changes, configuring Google/Render, and completing an interactive account login.

## Implemented flow

Preparation loads public configuration and creates a browser verifier/challenge before enabling the button. The click handler opens the backend start URL synchronously, with no preceding fetch, script load, timer or awaited operation. Touch devices use same-tab navigation. A null/throwing `window.open` automatically switches to the same-tab flow; there is also a visible same-tab option.

1. `/api/auth/google/start` stores short-lived OAuth state, browser binding, a Google PKCE verifier, an OpenID nonce and the frontend challenge in PostgreSQL. An HttpOnly, SameSite=Lax cookie binds the callback to that browser; it is Secure for HTTPS.
2. The browser navigates to Google's authorization endpoint with code flow, S256 PKCE, nonce and state. Only `openid email profile` scopes are requested.
3. Google redirects to the fixed backend callback. The backend atomically claims the state, verifies the browser cookie, and exchanges the authorization code server-side using the client secret and PKCE verifier.
4. The backend verifies the ID token signature against Google's keys, RS256, allowed Google issuer, client audience/authorized party, timestamps, subject, verified email and matching nonce. It creates/reuses the Google-subject FAN identity while preserving existing account-collision rules.
5. The backend redirects to the fixed frontend callback with a **60-second, single-use handoff ticket**, bound to the initiating browser's verifier. The fragment contains neither Google tokens nor an application JWT.
6. The callback removes the fragment immediately. In a popup it notifies the initiating tab through same-origin BroadcastChannel, with postMessage/storage compatibility paths. This does not depend solely on `window.opener` surviving Google COOP boundaries. In same-tab mode it redeems directly.
7. `/api/auth/google/exchange` checks the frontend verifier and consumes the ticket atomically before returning the existing application JWT/user response. Password signup/login and legacy verified-ID-token login remain available.

Cancelled consent, expired state, invalid credentials, account collisions, dependency errors and rate limits produce safe messages. Closing/disconnecting a popup leaves a retry/same-tab option. Expired database flows are cleaned up automatically. No in-memory OAuth session affinity is required across Render instances.

## Exact Google Cloud configuration

Use a **Web application** OAuth client. The current public client ID reported by production is:

```text
629780352893-3h2rbo81g8k0clmuveg3lj2oe3ej31d7.apps.googleusercontent.com
```

Confirm this is the client whose secret you configure in Render; do not mix clients/projects.

Authorized JavaScript origin:

```text
https://krikbuzz-flax-two.vercel.app
```

Authorized redirect URI — exact scheme, host and path, no trailing slash:

```text
https://krikbuzz-g6gx.onrender.com/api/auth/google/callback
```

The frontend `/auth/google/callback` is the app handoff page, **not** Google's authorization-code receiver. Do not substitute it for the backend URI above.

Publish the OAuth consent screen for production users. If the app remains in Testing, add the intended Google accounts as test users. Google can restrict embedded/in-app browsers; use a supported external browser rather than bypassing Google policy.

For local development, optionally authorize `http://localhost:5173` and the exact backend callback `http://localhost:18080/api/auth/google/callback` for a dedicated development Web client.

## Exact Render configuration

Keep all existing PostgreSQL, JWT, simulator, Gemini and VAPID settings. Set:

```text
GOOGLE_CLIENT_ID=<the Web client ID above>
GOOGLE_CLIENT_SECRET=<the secret for that same Web client, backend only>
GOOGLE_REDIRECT_URI=https://krikbuzz-g6gx.onrender.com/api/auth/google/callback
GOOGLE_FRONTEND_CALLBACK_URL=https://krikbuzz-flax-two.vercel.app/auth/google/callback
FRONTEND_URL=https://krikbuzz-flax-two.vercel.app
REDIS_ENABLED=true
REDIS_URL=<reachable managed Redis URL, including credentials/TLS as required>
```

`REDIS_URL` must not point to localhost on Render. Use `rediss://` when required by the Redis provider and verify its port, password and networking. The application intentionally does not bypass distributed rate limits during a Redis outage. Do not silently disable Redis to disguise a failed production dependency.

The callback URL must match Google Cloud exactly. The frontend callback origin must appear in `FRONTEND_URL`. Configuration validation accepts HTTPS production callbacks and loopback HTTP development callbacks only. Unconfigured redirect authentication reports unavailable without breaking email/password configuration.

Deploy the backend first. Flyway applies `V6__google_oauth_flows.sql`; the migration role needs table/index creation permissions. All backend instances share this table. Verify `/api/auth/google/config` returns the expected public client ID and `redirectEnabled: true`; this boolean confirms configuration shape, not external Google/Redis health.

Never place the Google client secret, database password or JWT signing key in any `VITE_*` variable or repository file. Do not log token-exchange request bodies or callback query strings containing authorization codes.

## Exact Vercel configuration

- Root Directory: **frontend**
- Framework: **Vite**
- Build Command: **npm run build**
- Output Directory: **dist**
- Production environment:

```text
VITE_API_BASE_URL=https://krikbuzz-g6gx.onrender.com
VITE_WS_BASE_URL=wss://krikbuzz-g6gx.onrender.com
```

The browser reads the public Google client ID from the backend; it does not need a separate frontend client-ID variable or any client secret.

`frontend/vercel.json` supplies SPA rewrites for direct login/callback routes, `Cross-Origin-Opener-Policy: same-origin-allow-popups`, callback no-store/no-referrer headers and service-worker cache control. Ensure no project/domain rule overrides that COOP value with `same-origin`. The Nginx deployment also sets the compatible COOP header. The service worker skips OAuth callback caching and advances its cache version.

Redeploy Vercel after saving environment values/configuration; Vite public variables are embedded at build time. This repository does not have connected Render/Vercel deployment credentials in the current agent session, so no production configuration change or deployment is asserted here.

## Verification

Automated local checks:

```sh
# From backend, Maven 3.9.11+ / Java 21:
sh .mvn/package-with-retry.sh verify
# From frontend:
npm test
npm run build
npx playwright test --reporter=line
# From repository root, against the real deployment:
python3 tests/contract/google-production.py
```

The production probe checks routes, COOP, CORS, start/callback behavior, cookie attributes, PKCE/nonce parameters and rejection of malformed credentials. It reports failures instead of treating legacy endpoints or dependency errors as success. It **cannot** complete Google consent or certify an actual account login.

Interactive acceptance after deployment:

1. Open the production `/login` URL directly. It must return 200 and display the app.
2. On desktop, choose Continue with Google and complete Google account selection/consent. Confirm the original tab reaches `/matches/demo`, with no ticket/token in its URL.
3. Cancel Google consent and close a popup; verify the UI remains signed out and allows retry/email login.
4. Choose Continue with Google in this tab. On a mobile browser, the primary button also uses this flow. Complete account login and confirm the same destination.
5. Verify normal email/password login still works. A Google attempt with an email already registered to a password account should ask for that password rather than silently link accounts.
6. Repeat in a supported mobile Safari/Chrome browser and verify the live score, predictions and chat as separate feature checks.

## Security and test boundaries

Backend tests exercise real signature rejection, audience/issuer/expiry checks, nonce binding, forged/missing/expired state, cookie attributes, one-use handoff/PKCE verification and unsafe redirect configuration. Browser tests cover desktop popup completion, mobile redirect, automatic blocked-popup fallback and cancellation with **simulated provider/backend responses**. They do not claim Google issued real tokens.

No successful production Google account login is claimed until the interactive steps complete against the deployed URLs. Permanent availability cannot be guaranteed against Google outages, revoked client configuration, browser restrictions or unhealthy PostgreSQL/Redis.

References: [Google OAuth web-server flow](https://developers.google.com/identity/protocols/oauth2/web-server), [OpenID Connect validation](https://developers.google.com/identity/openid-connect/openid-connect), [Google popup/COOP setup](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid), [Vercel Vite setup](https://vercel.com/docs/frameworks/frontend/vite).

## Latest executed local results

- **35 backend tests passed**, including JWT signature/claims/nonce checks, OAuth state and handoff protection, CORS, and Redis outage handling.
- **15 frontend unit tests passed**.
- **12 desktop/mobile browser tests passed**: eight OAuth transport scenarios with simulated provider responses plus four existing signup/live-score/offline journeys.
- Vite production build passed with the actual Render HTTPS/WSS URLs supplied as public build variables.
- Runtime dependency audit reported zero known production dependency vulnerabilities at execution time. Development tooling is outside that production-only audit.
- Git whitespace checks passed. No production deployment or real Google account login was completed by the agent.

## Follow-up after user configuration updates

Google accepted the exact production callback URI on recheck. The still-deployed application continued to report Redis rate-limiter HTTP 503; Vercel deep links remained 404 and the new redirect endpoints were absent. These code changes must be pushed/deployed before those production checks can pass. Recheck Redis after the Render deployment applies its updated environment.
