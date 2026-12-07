# Tezgah: second-hand marketplace for Android

Tezgah is a second-hand marketplace for buying and selling locally. Sellers post a listing with photos in under a minute, buyers browse and search the feed, save favorites and message the seller in real time.

It is a complete, working product. The repository has a native Android app (Kotlin, Jetpack Compose), a Kotlin backend (Ktor) and a module of models and validation rules that both of them use.

| Feed | Listing | Sell | Chat | Filters | Profile |
|---|---|---|---|---|---|
| ![Feed](docs/screenshots/01-feed.png) | ![Listing](docs/screenshots/02-detail.png) | ![Sell](docs/screenshots/03-sell.png) | ![Chat](docs/screenshots/04-chat.png) | ![Filters](docs/screenshots/05-filters.png) | ![Profile](docs/screenshots/06-profile.png) |

---

## Features

- **Feed with search and filters:** search with Turkish-aware matching (`ı/i`, `ş/s`, `ğ/g` and the rest), filter by category, city and price range, and sort by newest or price. Infinite scroll, pull to refresh.
- **Offline-friendly feed:** pages are cached in Room, so the last results open instantly and stay visible without a network.
- **Listings with photos:** up to 6 photos per listing. They are resized and compressed on the phone, location metadata is removed, and the upload runs in the background. It survives the app being closed and resumes where it stopped.
- **Favorites:** the heart responds instantly and rolls back if the server refuses.
- **Real-time chat:** buyer and seller talk about each listing. Messages arrive over a WebSocket, with unread counts and automatic reconnect.
- **Seller tools:** mark as sold, delete, see your listings and the status of their photo uploads.
- **Accounts:** email and password sign-up. When a session expires, the app returns to the sign-in screen.
- **Turkish and English**, light and dark theme, edge-to-edge layout.

---

## Architecture

```mermaid
flowchart LR
  subgraph App["Android app"]
    UI["Compose screens"] --> VM["ViewModels<br/>(StateFlow)"]
    VM --> Repo["Repositories"]
    Repo --> Room["Room<br/>feed cache"]
    Repo --> Api["Ktor client"]
    Repo --> Work["WorkManager<br/>photo uploads"]
    Work --> Api
  end
  subgraph Server["Ktor server"]
    Routes["REST routes<br/>+ WebSocket"] --> Repos["Repositories<br/>(Exposed)"]
    Repos --> DB[("SQLite")]
    Routes --> Images["Image store"]
    Routes --> Hub["Chat hub"]
  end
  Shared["shared module<br/>DTOs + validation rules"]
  Api -- "JSON over HTTPS" --> Routes
  Hub -- "push" --> Api
  Shared -.-> App
  Shared -.-> Server
```

```
shared/   DTOs, enums and validation rules, used by the app and the server
server/   Ktor backend: auth, listings, search, photos, chat
app/      Android app
  data/       API client, session, Room cache, repositories, background uploads
  di/         Hilt modules
  ui/         Compose screens and ViewModels, one package per feature
```

### Design decisions

- **One set of validation rules.** Title, description, price and other limits live in `shared/Validation.kt`. The app uses them for instant form feedback, and the server enforces the same rules, so the two can never disagree.
- **Keyset pagination.** The feed pages with a `(sort value, id)` cursor instead of offsets. New listings don't shift pages or create duplicates while the user scrolls.
- **Room as the single source for the feed.** A Paging 3 `RemoteMediator` writes pages to Room and the UI reads only from Room. Cached pages expire after 10 minutes, and other searches are pruned so the cache stays small.
- **Uploads that survive process death.** The app first creates the listing, then hands the prepared photos to WorkManager. Each photo is deleted after it uploads, so a retry continues with the remaining ones. Client errors (4xx) stop the job instead of retrying forever.
- **Messages over REST, pushes over WebSocket.** Sending is a normal request with a clear success or error. The WebSocket only delivers new messages, and the app merges them by id, so a message is never shown twice.

---

## Security and privacy

- Passwords are hashed with bcrypt (cost 12). Login takes the same time whether or not the email exists, so it does not reveal which emails have accounts.
- Sessions use signed JWTs (HMAC-SHA256, 30-day lifetime). A request with an invalid or expired token returns 401, and the app signs the user out.
- Sign-up and login are rate limited per client.
- Uploads are checked by their actual content (JPEG, PNG or WebP magic bytes), not by the file name. Each upload is limited to 5 MB and each listing to 6 photos. Stored files get random names.
- Only the owner can edit, mark as sold or delete a listing, and only the two people in a conversation can read it.
- On the phone, photos are re-encoded before upload, which removes EXIF data such as GPS location. App data is excluded from cloud backup, and debug builds allow plain HTTP only to the local emulator host.

---

## Testing

80 automated tests, run on every push by [GitHub Actions](.github/workflows/ci.yml):

| Module | Tests | What they cover |
|---|---|---|
| `shared` | 13 | Validation rules, query encoding and cache keys |
| `server` | 40 | Auth (including rate limits and token handling), listing ownership, search and Turkish folding, keyset paging, photo validation and size limits, chat access and unread counts, demo data. Each test runs against a real in-process server and database. |
| `app` | 27 | API client with a mock HTTP engine (errors, 401 sign-out), the feed `RemoteMediator` on an in-memory Room database, optimistic favorites with rollback, the refresh signal after publishing, form validation, chat message merging, and Compose UI tests for the listing card |

The app was also tested by hand on an Android 16 emulator, covering sign-in, browsing, search, filters, favorites, publishing with photos, chat with live replies and automatic sign-out.

```bash
./gradlew :shared:test :server:test :app:testDebugUnitTest
```

---

## Running it locally

Requirements: JDK 17 and the Android SDK (compile SDK 37).

**1. Start the server** (port 8080). On first start it creates demo users, 22 listings with images and a sample conversation:

```bash
./gradlew :server:run
```

Demo accounts (password `demo1234`): `ayse@demo.tezgah`, `mehmet@demo.tezgah`, `zeynep@demo.tezgah`.

**2. Install the app** on an emulator. The emulator reaches the server at `10.0.2.2:8080`:

```bash
./gradlew :app:installDebug
```

For a real device on the same network, pass the server address:

```bash
./gradlew :app:installDebug -Ptezgah.apiUrl=http://192.168.1.20:8080
```

### Server configuration

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `DATA_DIR` | `data` | SQLite database and uploaded images |
| `JWT_SECRET` | generated and saved in `DATA_DIR` | Token signing key; set it in production |
| `SEED_DEMO` | `true` with `run` | Create demo data on an empty database |

---

## API

| Method | Path | Auth | |
|---|---|---|---|
| `POST` | `/api/auth/register`, `/api/auth/login` | | Returns a token and the user |
| `GET` | `/api/listings` | optional | Feed: `q`, `category`, `city`, `minPrice`, `maxPrice`, `sort`, `cursor`, `limit` |
| `GET` | `/api/listings/{id}` | optional | Listing detail |
| `POST` | `/api/listings` | ✓ | Create a listing |
| `PATCH` / `DELETE` | `/api/listings/{id}` | owner | Edit, mark as sold, delete |
| `POST` | `/api/listings/{id}/photos` | owner | Multipart photo upload |
| `GET` | `/api/me`, `/api/me/listings`, `/api/me/favorites` | ✓ | Current user's data |
| `PUT` / `DELETE` | `/api/favorites/{listingId}` | ✓ | Add or remove a favorite |
| `GET` / `POST` | `/api/conversations` | ✓ | List conversations, or start one about a listing |
| `GET` / `POST` | `/api/conversations/{id}/messages` | member | Message history (`before`, `limit`), send a message |
| `WS` | `/api/ws` | ✓ | New-message push |
| `GET` | `/images/{name}` | | Listing photos (cached for a year) |

Prices are whole kuruş (1 TL = 100 kuruş) everywhere, so money is never stored as a floating-point number.

---

## Tech stack

**Android:** Kotlin, Jetpack Compose, Material 3, Navigation Compose (type-safe routes), Hilt, Ktor client (OkHttp), kotlinx.serialization, Paging 3, Room, WorkManager, DataStore, Coil

**Backend:** Kotlin, Ktor (Netty, JWT auth, WebSockets, rate limiting, status pages), Exposed, SQLite, bcrypt

**Testing and CI:** JUnit, Truth, Turbine, Robolectric, Compose UI tests, Ktor MockEngine and test host, GitHub Actions

---

## About

Built by Mustafa Mert, a mobile and full-stack developer in Istanbul. I'm available for freelance and full-time work: [github.com/mstfmert](https://github.com/mstfmert)
