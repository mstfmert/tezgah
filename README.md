# Tezgah: second-hand marketplace for Android

Tezgah is a second-hand marketplace for buying and selling locally. Sellers post a listing photo first in three short steps, buyers browse a 13-category catalog with detailed filters, make offers and message the seller in real time. Safety and privacy are designed in from the start: no phone numbers on listings, encrypted chat, scam warnings, phone verification, reporting with a moderation console, and a takedown process for rights holders.

The repository has a native Android app (Kotlin, Jetpack Compose) split into feature modules, a Kotlin backend (Ktor, PostgreSQL) and a module of models, the category catalog and validation rules that both of them use.

| Discover | Listing | Sell | Chat | Filters | Profile |
|---|---|---|---|---|---|
| ![Discover](docs/screenshots/01-feed.png) | ![Listing](docs/screenshots/02-detail.png) | ![Sell](docs/screenshots/03-sell.png) | ![Chat](docs/screenshots/04-chat.png) | ![Filters](docs/screenshots/05-filters.png) | ![Profile](docs/screenshots/06-profile.png) |

---

## Features

**Browsing**
- **Browse without an account.** The feed, search, filters and listing pages are public. Signing in is asked for only when you message, save, make an offer or sell.
- **A discovery home screen:** a large search field, category tiles, an "Under ₺2,000" shelf and shelves for phones, tech, home and fashion, recently viewed listings, and the full feed below. Each shelf opens as a filtered search.
- **A catalog that fits a general second-hand app:** 13 top categories and 62 subcategories, from phones, laptops, consoles and cameras to furniture, appliances, fashion, baby gear, sports, books, DIY, pet supplies, beauty, car parts and office equipment. Each subcategory has its own attributes: a phone listing has brand, model, storage, **RAM**, color, battery health, screen condition, IMEI registration, warranty and more. Vehicles and real estate are in the catalog but switched off until listings in them can be tied to verified ownership (e-Devlet EİDS).
- **Dependent suggestions:** picking a brand narrows the model suggestions (Apple → iPhone 15 Pro, Samsung → Galaxy S24 Ultra), in the listing form and in filters.
- **Search and filters:** Turkish-aware matching (`ı/i`, `ş/s`, `ğ/g` and the rest), category and subcategory, ranges and choices for attributes (RAM, storage, size, year), yes/no features, city and district, price range and sort. Active filters show as removable chips.
- **Saved searches** with a "new since you last looked" count and a notification when new listings arrive (checked in the background every few hours; Android 13+ asks for notification permission when you save a search, not at launch). A **home-screen widget** lists them with their new counts; a tap opens the search. **Recently viewed** listings are kept on the device only.
- **Shareable listing links.** A shared listing is a web link: the server answers it with a preview page (title, price and photo as Open Graph tags, so chat apps show a card, and nothing about the seller), and Android opens it straight in the app when installed (App Links, verified through `/.well-known/assetlinks.json`).

**Selling and buying**
- **Photo-first listing in three steps:** photos, then details, then price and location. The title suggests a category, the attributes for that category appear with suggestions, and a price hint shows the range of similar active listings. The draft survives the app being killed, and publishing twice after a timeout can't create a duplicate.
- **Photos that respect privacy:** resized and re-encoded on the phone, which strips EXIF data such as GPS location. Uploads run in the background and resume after the app is closed. The server makes a large and a thumbnail size, and the feed shows a ThumbHash blur while images load.
- **Offers inside the chat:** a buyer offers a price (at least 20% of the asking price), the seller accepts or declines, and the outcome shows in the conversation for both.
- **Real-time chat:** messages are pushed over a WebSocket and synced by sequence number, so nothing is lost or shown twice after a reconnect. Read receipts, unread counts and retry for failed sends. When the app is closed, the server sends a push notification (Firebase Cloud Messaging) without the message text; a tap opens the conversation.

**Trust and safety**
- **Phone verification:** people can verify a mobile number by SMS and sign in with it. Others only see a "Phone verified" badge, never the number.
- **Scam protection in chat:** a new conversation opens with safety tips. Messages with phone numbers, IBANs, "secure payment" links, deposit requests or invitations to WhatsApp are flagged: the sender is asked to confirm and the receiver sees a warning. Links are never clickable, and new accounts can't send links for 24 hours.
- **Report, block and moderate:** report a listing, a user or a single message. A listing reported by three different people is hidden until reviewed. Moderators work from a web console (`/admin`): dismiss, remove a listing or suspend an account, with every decision in an audit log.
- **Takedown requests (Law 5651):** anyone can ask for content to be removed with a public form, without an account. Requests get a reference number and are tracked against a 24-hour deadline.
- **Account and privacy controls:** active sessions with sign-out per device or everywhere, data export as JSON, account deletion with password confirmation (also from a web page for people who no longer have the app), marketing consent kept separate from the privacy notice. Crash reports and usage statistics (Firebase Crashlytics and Analytics) stay off until the person allows them, asked once with two equal choices and switchable at any time; no advertising ID.

**App quality**
- Turkish and English, light and dark theme, edge-to-edge layout.
- Updates through Google Play: an update that has waited two days downloads in the background and offers a restart; when the server requires a newer version, Play's full-screen update starts (or the store opens for builds that didn't come from Play). Marking an item sold may bring up Play's rating sheet, at most once every four months.
- Survives the process being killed in the background: the home search and filters, a half-written chat message and the listing draft come back as they were.
- Remote Config can change how often saved searches are checked and pause the rating prompt without a release.
- A Baseline Profile ships with the app, so start-up and the first scroll run precompiled code.
- Built for TalkBack: every tap target is labelled and at least 48 dp, buttons, switches and options carry their role and state, screen and section titles are headings, and form errors are announced as they appear. A unit test walks the semantics tree of the shared components to keep it that way.

---

## Architecture

```mermaid
flowchart LR
  subgraph App["Android app"]
    UI["Compose screens"] --> VM["ViewModels<br/>(StateFlow)"]
    VM --> UC["Use cases<br/>(domain)"]
    UC --> Repo["Repositories"]
    VM --> Repo
    Repo --> Room["Room<br/>feed cache"]
    Repo --> Api["Retrofit + OkHttp<br/>+ TokenManager"]
    Repo --> Work["WorkManager<br/>photo uploads"]
    Work --> Api
    Api --> Store["Encrypted session<br/>(Tink + Keystore)"]
  end
  subgraph Server["Ktor server"]
    Routes["REST /api/v1<br/>+ WebSocket"] --> Services["Services"]
    Services --> DB[("PostgreSQL<br/>Flyway")]
    Services --> Media["Image pipeline<br/>disk or S3"]
    Services --> Hub["Chat hub"]
    Outbox["Outbox worker"] --> DB
    Outbox --> Push["FCM push"]
    Admin["/admin console"] --> Services
  end
  Shared["shared module<br/>DTOs, catalog, rules,<br/>message safety"]
  Api -- "JSON over HTTPS" --> Routes
  Hub -- "events" --> Api
  Shared -.-> App
  Shared -.-> Server
```

### Modules

The Android app is split by feature. Feature modules don't depend on each other: navigation routes live in `core:ui`, and only `app` wires the screens together.

```mermaid
flowchart TD
  app --> home & favorites & listing & sell & chat & account
  home & favorites & listing & sell & chat & account --> coreui["core:ui"] & coredomain["core:domain"]
  coredomain --> coredata["core:data"]
  coreui --> coredata
  coredata --> shared
  server --> shared
  baselineprofile -. "profiles" .-> app
```

```
shared/            DTOs, the category catalog, validation rules, money parsing and formatting, Turkish text folding,
                   message safety checks
server/            Ktor backend: auth, phone verification, listings, search, photos, chat, offers, push,
                   moderation, takedowns, metrics
  src/dev/           local launcher with embedded PostgreSQL (not part of the production build)
app/               Application, MainActivity and the navigation graph
core/domain/       use cases: publishing a draft, home shelves, similar listings, loading a listing; the draft and its rules
core/data/         API client, token refresh, encrypted session, Room cache, repositories, uploads, Hilt module
core/ui/           theme, shared components, strings, navigation routes
core/testing/      test data shared by the module tests
feature/home/      discovery screen, feed, filters, saved searches
feature/favorites/ saved listings
feature/listing/   listing detail, seller profile
feature/sell/      the three-step listing form and editing
feature/chat/      conversations, chat, offers
feature/account/   sign-in, phone verification, profile, sessions, privacy, blocked users
baselineprofile/   Baseline Profile generator and start-up benchmarks
build-logic/       Gradle convention plugins
```

Use cases hold the rules that are more than a repository call: what makes a draft publishable and which step a server error belongs to, which home shelves are worth showing, how the "similar" shelf fills a quiet category from its department. View models call a use case where one exists and a repository directly for plain reads and writes, so there is no layer of pass-through classes.

Module build files stay short because the shared setup lives in four convention plugins in `build-logic/`: `tezgah.android.library` (SDK levels, Java 17, test dependencies), `tezgah.android.library.compose`, `tezgah.android.hilt` and `tezgah.android.feature`, which a feature module applies on its own to get Compose, Hilt, navigation, the core modules and image loading.

### Design decisions

- **One set of rules on both sides.** Listing limits, the catalog with its attributes and suggestions, offer rules and the message safety checks live in `shared/`. The app uses them for instant feedback, the server enforces the same code, so the two can never disagree.
- **PostgreSQL with plain SQL.** Flyway migrations, JDBC with a small transaction helper and no ORM. IDs are UUIDv7, so they sort by time and don't reveal how many listings or users exist.
- **Keyset pagination.** The feed pages with a `(sort value, id)` cursor instead of offsets, so new listings don't shift pages or create duplicates while scrolling.
- **Room as the single source for the feed.** A Paging 3 `RemoteMediator` writes pages to Room and the UI reads only from Room. Cached pages expire after 10 minutes and other searches are pruned.
- **Idempotent writes.** Creating a listing takes an `Idempotency-Key` (the draft id) and sending a message takes a client message id, so retries after a timeout are safe.
- **Transactional outbox.** Side effects such as push notifications, deleting photo files or purging a deleted account's messages are written in the same transaction as the change and run by a background worker, so a rollback or crash can't leave things half done.
- **Messages over REST, events over WebSocket.** Sending is a normal request with a clear success or error. The WebSocket only delivers events, and the app catches up with "after sequence N" whenever it reconnects or returns to the foreground.
- **Storage behind an interface.** Photos go to local disk in development and to any S3-compatible bucket (S3, Cloudflare R2, SeaweedFS) in production, with immutable cache headers for a CDN.

### Performance

The release build ships a Baseline Profile generated by `baselineprofile/` (start-up, scrolling the feed, opening a listing). Measured with Macrobenchmark on a Pixel 7 emulator (API 36), median cold start went from **1741 ms** without the profile to **1504 ms** with it, about 14% faster. Emulator numbers are indicative only; a real device is the reference. See [operations](docs/operations.md#releasing) to regenerate it.

---

## Security and privacy

**Sessions**
- In release builds the API host can be pinned to its public keys (a live key and a backup), so a certificate from a user-installed or compromised CA is refused.
- Short-lived access tokens (JWT, 15 minutes) and refresh tokens that rotate on every use. Reusing an old refresh token is treated as theft and revokes the whole session.
- The app refreshes one request at a time, so parallel calls never race on the rotating token. A rejected refresh signs the user out.
- On the phone the session is encrypted with Tink (AES-256-GCM) under a key held in the Android Keystore, then stored in DataStore.
- The WebSocket opens with a one-time ticket valid for 30 seconds, so a token never appears in a URL or a log.

**Phone verification**
- Codes expire after 5 minutes, are stored only as hashes and lock after 5 wrong guesses. Each number can get one code a minute and five an hour.
- Signing in by phone answers the same whether or not the number has an account, so it can't be used to find out who is registered.
- Numbers are encrypted, with a keyed hash for lookup. SMS sending sits behind an interface, ready for a provider.
- Before paying for an SMS the server can require a Google Play Integrity token: the app asks Play for one bound to a hash of the number, and the server has Google decode it and checks that it is for this app and this number, recent, from a build Play recognizes and from a device that passes integrity checks. When Google can't be reached the request is refused.

**Data at rest**
- Chat messages use envelope encryption: each conversation has its own random data key, stored only wrapped by a server key. Each message is sealed with AES-256-GCM and bound to its conversation, sequence number and sender, so ciphertext can't be moved between rows.
- Email addresses, phone numbers and takedown contact details are encrypted, with keyed hashes where a lookup is needed. Keys are versioned (`TEZGAH_KEYS`), so they can be rotated without re-encrypting old data at once.
- Passwords use bcrypt. Login takes the same time whether or not the email exists.

**Moderation**
- The moderator role is checked against the database on every request, so removing it takes effect at once.
- For a reported message, only that one message is decrypted for the moderator, never the rest of the conversation.
- Suspending an account signs it out everywhere and hides its listings. Every decision is written to an audit log.
- The console is a static page with a strict Content Security Policy, no inline scripts and `X-Frame-Options: DENY`; the token lives only in the tab's session storage.

**Personal data (KVKK / GDPR)**
- Public profiles show only a display name, the join date and a phone-verified badge: never an email, phone number or exact location.
- Sign-up records which version of the privacy notice was accepted. Marketing consent is a separate, optional choice.
- Users can export their data and delete their account. Deletion removes listings, favorites and sessions at once, anonymizes the account, and purges its messages after 180 days.
- Push notifications carry the sender's name and the listing title, never the message text.
- Crash reports and usage statistics need their own explicit yes on the device, off by default and withdrawable at any time; Analytics never gets advertising storage or the advertising ID.
- What is stored, where and for how long: [docs/data-safety.md](docs/data-safety.md), which also has the Google Play Data safety answers.

**Abuse**
- Rate limits on sign-in, SMS codes, messages, new listings, reports and takedown requests.
- Uploads are checked by their real content and decoded, re-encoded and resized on the server. Size and count limits apply, and stored files get random names.
- Only the owner can change a listing, and only the two people in a conversation can read, make offers in or report its messages.

---

## Testing

237 automated tests, run on every push by [GitHub Actions](.github/workflows/ci.yml):

| Module | Tests | What they cover |
|---|---|---|
| `shared` | 58 | Catalog integrity (every attribute, suggestion and dependent suggestion resolves), category suggestions (including Turkish look-alike words), validation and offer rules, money parsing, message safety detection, Turkish folding, query encoding, the integrity hash being the same for every way of writing a number |
| `server` | 100 | Auth, refresh rotation and reuse detection, WebSocket tickets, phone codes and their limits, listings and ownership, idempotency, search, attribute filters and paging, photo processing and S3 signing, chat sync and encryption, offers, push queueing, safety flags, reports and auto-hide, moderation and suspension, takedowns, blocking, metrics, data export and account deletion, shared listing pages (escaped Open Graph tags, 404 for hidden listings), `assetlinks.json`, and Play Integrity verdicts (wrong app, wrong number, stale, unrecognized build, untrusted device, Google errors all refused). Each test runs against a real server and a fresh PostgreSQL database. |
| Android modules | 71 | Accessibility of the shared components (labelled 48 dp tap targets, switch rows as one toggle, headings), use cases (publishing a draft and mapping server field errors to the right step, home shelves that drop thin or failing ones, the similar shelf borrowing from its department, a deleted listing leaving "Recently viewed"), Retrofit API client against MockWebServer (token refresh and retry, one shared refresh for many parallel calls without a deadlock, signed-out fallback for the public feed, sign-out on a rejected refresh, error mapping, catalog ETag, multipart upload, idempotency header, Play Integrity token bound to the number on SMS code calls), certificate pinning against an HTTPS MockWebServer (a trusted certificate with an unpinned key is refused), push-token registration, the analytics and crash-report consent (off until allowed, the one-time answer remembered), chat push data turned into a safe deep link, `TokenManager` (single refresh under parallel calls), the feed `RemoteMediator` on in-memory Room, optimistic favorites with rollback, listing draft validation per step, saved-search alerts (only listings not yet announced, reset when a search is opened), home-screen widget rows (named like the home screen, searches with news first), the home search surviving process death through a parcelled Bundle, chat merging, and Compose UI tests for the listing card |
| Screenshots | 4 | Roborazzi golden images of the shared components (listing cards, settings rows, buttons, empty state) in light and dark theme, stored in `core/ui/src/test/screenshots` and compared in CI |
| On a device | 4 | The real app on an emulator: the bottom bar and system back (Compose + Espresso), and Google's Accessibility Test Framework over the shared components in both themes |

```bash
./gradlew :shared:test :server:test testDebugUnitTest   # JVM tests
./gradlew verifyRoborazziDebug                          # screenshots (recordRoborazziDebug to update)
./gradlew connectedDebugAndroidTest                     # on a connected device or emulator
```

---

## Running it locally

Requirements: JDK 17 and the Android SDK (compile SDK 37). No database install is needed for development.

**1. Start the server** on port 8080. It starts PostgreSQL from embedded binaries (data kept in `server/data/`) and, on an empty database, creates demo users, 31 listings with real photos ([credits](server/src/main/resources/demo/photos/CREDITS.md)) and a sample conversation:

```bash
./gradlew :server:run
```

Demo accounts (password `demo1234`): `ayse@demo.tezgah`, `mehmet@demo.tezgah`, `zeynep@demo.tezgah`, and `moderator@demo.tezgah` for the console at `http://localhost:8080/admin`. In development, SMS codes are written to the server log.

**2. Install the app** on an emulator, which reaches the server at `10.0.2.2:8080`:

```bash
./gradlew :app:installDebug
```

For a real device on the same network, pass the server address:

```bash
./gradlew :app:installDebug -Ptezgah.apiUrl=http://192.168.1.20:8080
```

### Running with Docker

`compose.yaml` runs PostgreSQL, the server image and a nightly backup job. Copy `.env.example` to `.env`, fill in the secrets, then:

```bash
docker compose up --build
```

Add `--profile s3` to store photos in a local SeaweedFS bucket instead of on disk.

### Server configuration

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL` | required | `jdbc:postgresql://host:5432/tezgah` |
| `DATABASE_USER`, `DATABASE_PASSWORD` | | Database credentials |
| `DATABASE_POOL_SIZE` | `10` | Connection pool size |
| `PORT` | `8080` | HTTP port |
| `DATA_DIR` | `data` | Uploaded images (without S3) and, when not set below, generated keys |
| `JWT_SECRET` | generated and saved in `DATA_DIR` | Token signing key (32+ characters); set it in production |
| `TEZGAH_KEYS` | generated and saved in `DATA_DIR` | Encryption keys, newest first: `k2:base64,k1:base64` |
| `MIN_VERSION_CODE` | `1` | Older app builds are asked to update |
| `PRIVACY_CONTACT` | `privacy@tezgah.local` | Shown in the privacy notice |
| `MODERATOR_EMAILS` | | Comma-separated accounts that get the moderator role |
| `METRICS_TOKEN` | | Bearer token for Prometheus metrics at `/metrics`; off when empty |
| `MEDIA_S3_*`, `MEDIA_PUBLIC_URL` | | Store photos in an S3-compatible bucket |
| `FIREBASE_SERVICE_ACCOUNT_FILE` | | Firebase key for push notifications; logged instead when empty |
| `PUBLIC_URL` | the request's host | Public address of the server, for absolute links in shared listing pages |
| `ANDROID_CERT_SHA256` | | Comma-separated SHA-256 fingerprints of the app's signing certificates, published in `assetlinks.json` for App Links |
| `PLAY_INTEGRITY_SERVICE_ACCOUNT_FILE` | | Google service account that may decode Play Integrity tokens; SMS code requests then need a valid token. Off when empty |
| `SEED_DEMO` | `true` with `run` | Create demo data on an empty database |
| `RESET_DEMO` | `false` | With `run` only: wipe the local development database first, so it is reseeded with the current demo data |

Deploying, backups and the restore drill, metrics and logs, push, SMS, moderation, takedowns and releasing are covered in **[docs/operations.md](docs/operations.md)**. Putting the app on Google Play internal testing (store texts, graphics, Play Console steps) is in **[docs/play-store](docs/play-store/README.md)**.

---

## API

All endpoints are under `/api/v1`. Errors return `{"code", "message", "fields"}` with a stable `code` the app maps to a message. The full specification is served at `/api/openapi.yaml`.

| Method | Path | Auth | |
|---|---|---|---|
| `GET` | `/config`, `/catalog` | | Minimum app version; the category catalog (ETag) |
| `POST` | `/auth/register`, `/auth/login` | | Returns tokens and the user |
| `POST` | `/auth/phone/code`, `/auth/phone/login` | | Sign in with an SMS code |
| `POST` | `/auth/refresh` | | Rotates the refresh token |
| `POST` | `/auth/logout`, `/auth/logout-all` | ✓ | Ends this session or every session |
| `GET` / `PATCH` / `DELETE` | `/me` | ✓ | Own account; deletion needs the password |
| `POST` | `/me/phone/code`, then `POST` / `DELETE /me/phone` | ✓ | Verify or remove a phone number |
| `POST` | `/me/export` | ✓ | All personal data as JSON |
| `GET` / `DELETE` | `/me/sessions`, `/me/sessions/{id}` | ✓ | Signed-in devices |
| `PUT` / `DELETE` | `/me/push-token` | ✓ | Register this session for push notifications |
| `GET` / `POST` / `DELETE` | `/me/saved-searches`, `/me/saved-searches/{id}` | ✓ | Saved searches; `POST .../{id}/seen` resets the new count |
| `GET` | `/me/listings`, `/me/favorites`, `/me/blocks` | ✓ | Own lists |
| `GET` | `/listings` | optional | Feed: `q`, `category`, `city`, `district`, `minPrice`, `maxPrice`, `sort`, attribute filters, `cursor`, `limit` |
| `GET` | `/listings/{id}` | optional | Listing detail |
| `POST` | `/listings` | ✓ | Create a listing (`Idempotency-Key`) |
| `PATCH` / `DELETE` | `/listings/{id}` | owner | Edit, mark as sold, delete |
| `POST` / `DELETE` | `/listings/{id}/photos`, `/listings/{id}/photos/{photoId}` | owner | Add or remove a photo |
| `GET` | `/price-hint` | | Price range of similar listings |
| `GET` | `/users/{id}`, `/users/{id}/listings` | | Public profile and listings |
| `PUT` / `DELETE` | `/favorites/{listingId}` | ✓ | Save or unsave |
| `GET` / `POST` | `/conversations` | ✓ | List conversations, or start one about a listing |
| `GET` | `/conversations/{id}` | member | One conversation |
| `GET` / `POST` | `/conversations/{id}/messages` | member | History (`afterSeq`, `beforeSeq`, `limit`); send |
| `POST` | `/conversations/{id}/offers`, `/conversations/{id}/offers/{offerId}/respond` | member | Make an offer; accept or decline it |
| `POST` | `/conversations/{id}/read` | member | Read receipt |
| `POST` | `/ws-ticket`, then `WS /ws?ticket=` | ✓ | Real-time events |
| `POST` | `/reports` | ✓ | Report a listing, user or message |
| `PUT` / `DELETE` | `/blocks/{userId}` | ✓ | Block or unblock |
| `GET` | `/admin/me`, `/admin/reports`, `/admin/takedowns`, `/admin/suspended`, `/admin/log` | moderator | Moderation queues and audit log |
| `POST` | `/admin/reports/{target}/{id}/resolve`, `/admin/takedowns/{id}/resolve`, `/admin/users/{id}/unsuspend` | moderator | Moderation decisions |

Outside the API: `/health`, `/media/...` (photos), `/listing/{id}` (preview page for shared links), `/.well-known/assetlinks.json` (App Links), `/legal/privacy`, `/legal/takedown` (content takedown form), `/account/delete` (web page for account deletion), `/admin` (moderation console) and `/metrics` (with `METRICS_TOKEN`).

Prices are whole kuruş (1 TL = 100 kuruş) everywhere, so money is never a floating-point number.

---

## Tech stack

**Android:** Kotlin, Jetpack Compose, Material 3, Navigation Compose (type-safe routes), Hilt, Retrofit + OkHttp (auth interceptor and token authenticator, WebSocket chat), kotlinx.serialization, Paging 3, Room, WorkManager, DataStore, Tink, Coil, Baseline Profiles, Firebase (Cloud Messaging, Crashlytics, Analytics, Remote Config), Google Play In-App Updates, In-App Review and Play Integrity, OkHttp certificate pinning, an XML (RemoteViews) home-screen widget

**Backend:** Kotlin, Ktor (Netty, JWT auth, WebSockets, rate limiting, status pages, compression), PostgreSQL, Flyway, HikariCP, bcrypt, Micrometer with Prometheus, Firebase Cloud Messaging (HTTP v1), S3 (Signature V4), JSON logging

**Build, testing and CI:** Gradle convention plugins and a version catalog, ktlint (Spotless), detekt with Compose rules, Android Lint as errors, JUnit, Truth, Turbine, Robolectric, Compose UI tests, OkHttp MockWebServer, Ktor test host, embedded PostgreSQL, Macrobenchmark, GitHub Actions (tests on every push; tagged releases build the server image and a signed App Bundle), Docker

---

## About

Built by Mustafa Mert, a mobile and full-stack developer in Istanbul. I'm available for freelance and full-time work: [github.com/mstfmert](https://github.com/mstfmert)
