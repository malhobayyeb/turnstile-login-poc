# Cloudflare Turnstile Login POC

Minimal, standalone proof-of-concept demonstrating server-side Cloudflare Turnstile verification across a Spring Boot 2.7.16 (Java 8) API, a vanilla web frontend, and a Kotlin Android app—without requiring your backend to run on Cloudflare.

> **POC Disclaimer:** Hardcoded demo credentials (`Mohammad` / `abcd1234`), open CORS (`@CrossOrigin`), and Android cleartext local HTTP (`10.0.2.2:8080`) are strictly for local testing. Harden authentication, CORS, TLS, and secret management before production use.

## Structure

- `poc-backend/` — Spring Boot 2.7.16 (Java 8) API exposing `POST /login` with server-side Cloudflare Siteverify validation, `localhost` hostname enforcement, and descriptive JSON error responses.
- `poc-web/` — Zero-dependency HTML + Node HTTP server (`http://localhost:3000`) displaying a login form, Turnstile widget, raw Cloudflare response, and a single-use token replay button.
- `poc-android/` — Minimal Kotlin Android app (zero third-party UI/HTTP libraries) embedding Turnstile in a `WebView` (`https://localhost` base origin) and posting tokens natively to `http://10.0.2.2:8080/login`.

## Prerequisites

- Java 8 (JDK 1.8) and Maven 3.6+ (`poc-backend`, pinned to Spring Boot 2.7.16; building on JDK 9+ automatically enforces `--release 8`)
- Node.js 18+ (`poc-web`)
- Android SDK 34 + JDK 17 for Android Gradle Plugin 8.5 (`poc-android`, compiles to Java 8 bytecode; optional)
- A Cloudflare account with a Turnstile widget

## Quick Start

### 1. Create a Turnstile Widget

1. Open the [Cloudflare Dashboard](https://dash.cloudflare.com) → **Turnstile** → **Add widget manually**.
2. Add `localhost` under **Hostname Management**.
3. Select **Managed** mode and click **Create** to get your **Site Key** and **Secret Key**.

*(Note: `poc-backend` enforces `hostname == "localhost"` by default; override via `TURNSTILE_EXPECTED_HOSTNAME` for another domain. Cloudflare's dummy test secret returns `example.com`, so it is rejected under the default `localhost` check.)*

### 2. Run the Backend (`poc-backend`)

Pass your secret via environment variable (recommended so you never edit tracked files) or replace `YOUR_TURNSTILE_SECRET_KEY` in `poc-backend/src/main/java/com/example/turnstile/App.java`:

```bash
cd poc-backend
TURNSTILE_SECRET_KEY=<your-secret-key> mvn spring-boot:run
```

### 3. Run the Web Frontend (`poc-web`)

Pass your site key via environment variable or replace `YOUR_TURNSTILE_SITE_KEY` in `poc-web/index.html`:

```bash
cd poc-web
TURNSTILE_SITE_KEY=<your-site-key> npm start
```

Open `http://localhost:3000`, complete the Turnstile widget, and log in with:

- **Username:** `Mohammad`
- **Password:** `abcd1234`

Click **Replay last token** after a successful login to verify Cloudflare rejects reused live tokens with `403` (`timeout-or-duplicate`).

### 4. Run the Android App (`poc-android`)

Replace `YOUR_TURNSTILE_SITE_KEY` in `poc-android/app/src/main/java/com/example/turnstile/MainActivity.kt`, then build and install on a running Android emulator while `poc-backend` is running on `:8080`:

```bash
cd poc-android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.example.turnstile/.MainActivity
```

## API Responses (`POST /login`)

Request JSON: `{ "username": "...", "password": "...", "turnstileToken": "..." }`

| Status | Meaning |
| --- | --- |
| `200` | Turnstile verified (`hostname == "localhost"`) and credentials matched |
| `400` | Malformed JSON, missing/oversized token, or missing credentials |
| `401` | Turnstile verified, invalid username or password |
| `403` | Invalid, expired, replayed (`timeout-or-duplicate`), or hostname-mismatched token |
| `405` / `415` | Non-POST method or non-JSON `Content-Type` |
| `500` / `502` / `504` | Missing/invalid server secret, Cloudflare unreachable, or timeout |

## Git Hooks

Enable the repository's local secret-guard and Conventional Commits hooks after cloning:

```bash
git config core.hooksPath .githooks
git config commit.template .gitmessage
```

## License

[MIT](LICENSE)
