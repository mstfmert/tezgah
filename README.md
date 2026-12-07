# Tezgah: second-hand marketplace for Android

Tezgah is a second-hand marketplace for buying and selling locally. Sellers post a listing photo first in three short steps, buyers browse a 12-category catalog with filters, save favorites and message the seller in real time. Safety and privacy are designed in from the start: no phone numbers on listings, encrypted chat, scam warnings and one-tap reporting.

The repository has a native Android app (Kotlin, Jetpack Compose), a Kotlin backend (Ktor, PostgreSQL) and a module of models, the category catalog and validation rules that both of them use.

| Feed | Listing | Sell | Chat | Filters | Profile |
|---|---|---|---|---|---|
| ![Feed](docs/screenshots/01-feed.png) | ![Listing](docs/screenshots/02-detail.png) | ![Sell](docs/screenshots/03-sell.png) | ![Chat](docs/screenshots/04-chat.png) | ![Filters](docs/screenshots/05-filters.png) | ![Profile](docs/screenshots/06-profile.png) |

---

## Features

- **Browse without an account.** The feed, search, filters and listing pages are public. Signing in is asked for only when you message, save or sell.
- **A catalog that fits a general second-hand app:** 12 top categories and 48 subcategories (phones, computers, appliances, fashion, home, baby, sports, hobbies, car parts and more), with category attributes such as brand, storage, size or wheel size. Vehicles and real estate are in the catalog but switched off until listings in them can be tied to verified ownership (e-Devlet EİDS). The catalog is served by the server with an ETag, and the app ships a bundled copy so it works on first launch.
- **Search and filters:** Turkish-aware matching (`ı/i`, `ş/s`, `ğ/g` and the rest), category and subcategory, filterable attributes, city and district, price range and sort.
- **Photo-first listing in three steps:** photos, then details, then price and location. The title suggests a category, required attributes appear for the chosen category, and a price hint shows the range of similar active listings. The draft survives the app being killed, and publishing twice after a timeout can't create a duplicate.
- **Photos that respect privacy:** resized and re-encoded on the phone, which strips EXIF data such as GPS location. Uploads run in the background and resume after the app is closed. The server makes a large and a thumbnail size, and the feed shows a ThumbHash blur while images load.
- **Real-time chat:** messages are pushed over a WebSocket and synced by sequence number, so nothing is lost or shown twice after a reconnect. Read receipts, unread counts and retry for failed sends.
- **Scam protection in chat:** a new conversation opens with safety tips. Messages with phone numbers, IBANs, "secure payment" links, deposit requests or invitations to WhatsApp are flagged: the sender is asked to confirm and the receiver sees a warning. Links are never clickable, and new accounts can't send links for 24 hours.
- **Report and block:** report a listing, a user or a single message. A listing reported by three different people is hidden until reviewed. Blocking stops messages both ways.
- **Account and privacy controls:** active sessions with sign-out per device or everywhere, data export as JSON, account deletion with password confirmation (also from a web page for people who no longer have the app), marketing consent kept separate from the privacy notice.
- **Turkish and English**, light and dark theme, edge-to-edge layout, and a forced-update screen when the server requires a newer app version.

---

## Architecture

```mermaid
flowchart LR
  subgraph App["Android app"]
    UI["Compose screens"] --> VM["ViewModels<br/>(StateFlow)"]
    VM --> Repo["Repositories"]
    Repo --> Room["Room<br/>feed cache"]
    Repo --> Api["Ktor client<br/>+ TokenManager"]
    Repo --> Work["WorkManager<br/>photo uploads"]
    Work --> Api
    Api --> Store["Encrypted session<br/>(Tink + Keystore)"]
  end
  subgraph Server["Ktor server"]
    Routes["REST /api/v1<br/>+ WebSocket"] --> Services["Services"]
    Services --> DB[("PostgreSQL<br/>Flyway")]
    Services --> Media["Image pipeline<br/>+ storage"]
    Services --> Hub["Chat hub"]
    Outbox["Outbox worker"] --> DB
  end
  Shared["shared module<br/>DTOs, catalog, rules,<br/>message safety"]
  Api -- "JSON over HTTPS" --> Routes
  Hub -- "push" --> Api
  Shared -.-> App
  Shared -.-> Server
```

```
shared/   DTOs, the category catalog, validation rules, Turkish text folding, message safety checks
server/   Ktor backend: auth and sessions, listings, search, photos, chat, reports, privacy
  src/dev/    local launcher with embedded PostgreSQL (not part of the production build)
app/      Android app
  data/       API client, token refresh, encrypted session, Room cache, repositories, uploads
  di/         Hilt modules
  ui/         Compose screens and ViewModels, one package per feature
```

### Design decisions

- **One set of rules on both sides.** Listing limits, the catalog with its required attributes and the message safety checks live in `shared/`. The app uses them for instant feedback, the server enforces the same code, so the two can never disagree.
- **PostgreSQL with plain SQL.** Flyway migrations, JDBC with a small transaction helper and no ORM. IDs are UUIDv7, so they sort by time and don't reveal how many listings or users exist.
- **Keyset pagination.** The feed pages with a `(sort value, id)` cursor instead of offsets, so new listings don't shift pages or create duplicates while scrolling.
- **Room as the single source for the feed.** A Paging 3 `RemoteMediator` writes pages to Room and the UI reads only from Room. Cached pages expire after 10 minutes and other searches are pruned.
- **Idempotent writes.** Creating a listing takes an `Idempotency-Key` (the draft id) and sending a message takes a client message id, so retries after a timeout are safe.
- **Transactional outbox.** Side effects such as deleting photo files or purging a deleted account's messages are written in the same transaction as the change and run by a background worker, so a rollback or crash can't leave things half done.
- **Messages over REST, pushes over WebSocket.** Sending is a normal request with a clear success or error. The WebSocket only delivers events, and the app catches up with "after sequence N" whenever it reconnects or returns to the foreground.

---

## Security and privacy

**Sessions**
- Short-lived access tokens (JWT, 15 minutes) and refresh tokens that rotate on every use. Reusing an old refresh token is treated as theft and revokes the whole session.
- The app refreshes one request at a time, so parallel calls never race on the rotating token. A rejected refresh signs the user out.
- On the phone the session is encrypted with Tink (AES-256-GCM) under a key held in the Android Keystore, then stored in DataStore.
- The WebSocket opens with a one-time ticket valid for 30 seconds, so a token never appears in a URL or a log.

**Data at rest**
- Chat messages use envelope encryption: each conversation has its own random data key, stored only wrapped by a server key. Each message is sealed with AES-256-GCM and bound to its conversation, sequence number and sender, so ciphertext can't be moved between rows.
- Email addresses are encrypted, with a keyed hash for login lookup. Keys are versioned (`TEZGAH_KEYS`), so they can be rotated without re-encrypting old data at once.
- Passwords use bcrypt. Login takes the same time whether or not the email exists.

**Personal data (KVKK / GDPR)**
- Public profiles show only a display name and the join date: never an email, phone number or exact location.
- Sign-up records which version of the privacy notice was accepted. Marketing consent is a separate, optional choice.
- Users can export their data and delete their account. Deletion removes listings, favorites and sessions at once, anonymizes the account, and purges its messages after 180 days.

**Abuse**
- Rate limits on sign-in, messages, new listings and reports.
- Uploads are checked by their real content and decoded, re-encoded and resized on the server. Size and count limits apply, and stored files get random names.
- Only the owner can change a listing, and only the two people in a conversation can read or report its messages.

---

## Testing

137 automated tests, run on every push by [GitHub Actions](.github/workflows/ci.yml):

| Module | Tests | What they cover |
|---|---|---|
| `shared` | 41 | Catalog integrity, category suggestions (including Turkish look-alike words), validation rules, message safety detection, Turkish folding, query encoding |
| `server` | 59 | Auth, refresh rotation and reuse detection, WebSocket tickets, listings and ownership, idempotency, search and paging, photo processing, chat sync and encryption, safety flags, reports and auto-hide, blocking, data export and account deletion. Each test runs against a real server and a fresh PostgreSQL database. |
| `app` | 37 | API client on a mock HTTP engine (token refresh and retry, sign-out on a rejected refresh, error mapping, idempotency header), `TokenManager` (single refresh under parallel calls), the feed `RemoteMediator` on in-memory Room, optimistic favorites with rollback, listing draft validation per step, chat merging, and Compose UI tests for the listing card |

```bash
./gradlew :shared:test :server:test :app:testDebugUnitTest
```

---

## Running it locally

Requirements: JDK 17 and the Android SDK (compile SDK 37). No database install is needed for development.

**1. Start the server** on port 8080. It starts PostgreSQL from embedded binaries (data kept in `server/data/`) and, on an empty database, creates demo users, listings with photos and a sample conversation:

```bash
./gradlew :server:run
```

Demo accounts (password `demo1234`): `ayse@demo.tezgah`, `mehmet@demo.tezgah`, `zeynep@demo.tezgah`.

**2. Install the app** on an emulator, which reaches the server at `10.0.2.2:8080`:

```bash
./gradlew :app:installDebug
```

For a real device on the same network, pass the server address:

```bash
./gradlew :app:installDebug -Ptezgah.apiUrl=http://192.168.1.20:8080
```

### Running with Docker

`compose.yaml` runs PostgreSQL and the server image. Copy `.env.example` to `.env`, fill in the secrets, then:

```bash
docker compose up --build
```

### Server configuration

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL` | required | `jdbc:postgresql://host:5432/tezgah` |
| `DATABASE_USER`, `DATABASE_PASSWORD` | | Database credentials |
| `PORT` | `8080` | HTTP port |
| `DATA_DIR` | `data` | Uploaded images and, when not set below, generated keys |
| `JWT_SECRET` | generated and saved in `DATA_DIR` | Token signing key (32+ characters); set it in production |
| `TEZGAH_KEYS` | generated and saved in `DATA_DIR` | Encryption keys, newest first: `k2:base64,k1:base64` |
| `MIN_VERSION_CODE` | `1` | Older app builds are asked to update |
| `PRIVACY_CONTACT` | `privacy@tezgah.local` | Shown in the privacy notice |
| `SEED_DEMO` | `true` with `run` | Create demo data on an empty database |

---

## API

All endpoints are under `/api/v1`. Errors return `{"code", "message", "fields"}` with a stable `code` the app maps to a message.

| Method | Path | Auth | |
|---|---|---|---|
| `GET` | `/config`, `/catalog` | | Minimum app version; the category catalog (ETag) |
| `POST` | `/auth/register`, `/auth/login` | | Returns tokens and the user |
| `POST` | `/auth/refresh` | | Rotates the refresh token |
| `POST` | `/auth/logout`, `/auth/logout-all` | ✓ | Ends this session or every session |
| `GET` / `PATCH` / `DELETE` | `/me` | ✓ | Own account; deletion needs the password |
| `POST` | `/me/export` | ✓ | All personal data as JSON |
| `GET` / `DELETE` | `/me/sessions`, `/me/sessions/{id}` | ✓ | Signed-in devices |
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
| `GET` / `POST` | `/conversations/{id}/messages` | member | History (`afterSeq`, `beforeSeq`, `limit`); send |
| `POST` | `/conversations/{id}/read` | member | Read receipt |
| `POST` | `/ws-ticket`, then `WS /ws?ticket=` | ✓ | Real-time events |
| `POST` | `/reports` | ✓ | Report a listing, user or message |
| `PUT` / `DELETE` | `/blocks/{userId}` | ✓ | Block or unblock |

Outside the API: `/health`, `/media/...` (photos), `/legal/privacy` and `/account/delete` (web page for account deletion).

Prices are whole kuruş (1 TL = 100 kuruş) everywhere, so money is never a floating-point number.

---

## Tech stack

**Android:** Kotlin, Jetpack Compose, Material 3, Navigation Compose (type-safe routes), Hilt, Ktor client (OkHttp), kotlinx.serialization, Paging 3, Room, WorkManager, DataStore, Tink, Coil

**Backend:** Kotlin, Ktor (Netty, JWT auth, WebSockets, rate limiting, status pages, compression), PostgreSQL, Flyway, HikariCP, bcrypt

**Testing and CI:** JUnit, Truth, Turbine, Robolectric, Compose UI tests, Ktor MockEngine and test host, embedded PostgreSQL, GitHub Actions, Docker

---

## About

Built by Mustafa Mert, a mobile and full-stack developer in Istanbul. I'm available for freelance and full-time work: [github.com/mstfmert](https://github.com/mstfmert)
