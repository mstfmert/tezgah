# Running Tezgah in production

How to deploy and operate the server, and what each optional service needs. For the code layout and
the security design, see the [README](../README.md).

- [Deploying](#deploying)
- [Configuration](#configuration)
- [Photos: disk or S3 / R2](#photos-disk-or-s3--r2)
- [Monitoring and logs](#monitoring-and-logs)
- [Backups and the restore drill](#backups-and-the-restore-drill)
- [Push notifications](#push-notifications)
- [Phone verification and SMS](#phone-verification-and-sms)
- [Moderation](#moderation)
- [Content takedown requests (Law 5651)](#content-takedown-requests-law-5651)
- [Releasing](#releasing)
- [Known gaps](#known-gaps)

---

## Deploying

The server is one container image and a PostgreSQL 18 database. `compose.yaml` runs both, plus a
nightly backup job:

```bash
cp .env.example .env     # fill in the secrets (openssl rand -base64 48)
docker compose up -d --build
```

- Database migrations (Flyway) run when the server starts. A new version is deployed by pulling the
  new image and restarting: `docker compose pull && docker compose up -d`.
- Released images are published to `ghcr.io/<owner>/<repo>/server:<tag>` by the release workflow.
- `GET /health` answers 200 when the server is up; the image's `HEALTHCHECK` uses it.
- Put the server behind a TLS-terminating proxy (Caddy, nginx, a load balancer). Release builds of
  the app only talk HTTPS.
- The server runs as a non-root user and keeps uploads (when not on S3) in the `/data` volume.

## Configuration

All settings are environment variables. Only the first group is required.

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL` | required | `jdbc:postgresql://host:5432/tezgah` |
| `DATABASE_USER`, `DATABASE_PASSWORD` | | Database credentials |
| `DATABASE_POOL_SIZE` | `10` | HikariCP pool size |
| `JWT_SECRET` | generated into `DATA_DIR` | Token signing key, 32+ characters. Set it explicitly in production. |
| `TEZGAH_KEYS` | generated into `DATA_DIR` | Encryption keys, newest first: `k2:base64,k1:base64`. Add a key at the front to rotate; data under older keys stays readable while they are listed. |
| `PORT` | `8080` | HTTP port |
| `DATA_DIR` | `data` | Uploaded photos (without S3) and generated secrets |
| `MIN_VERSION_CODE` | `1` | App builds below this are shown a forced-update screen |
| `PRIVACY_CONTACT` | `privacy@tezgah.local` | Contact address shown in the privacy notice |
| `MODERATOR_EMAILS` | empty | Comma-separated accounts that get the moderator role |
| `METRICS_TOKEN` | empty | Bearer token for `GET /metrics`; empty switches the endpoint off |
| `MEDIA_S3_ENDPOINT`, `MEDIA_S3_BUCKET`, `MEDIA_S3_REGION`, `MEDIA_S3_ACCESS_KEY`, `MEDIA_S3_SECRET_KEY`, `MEDIA_PUBLIC_URL` | empty | Photos in S3-compatible storage, see below |
| `FIREBASE_SERVICE_ACCOUNT_FILE` | empty | Path to a Firebase service-account key; enables push notifications |
| `SEED_DEMO` | `false` (`true` with `./gradlew :server:run`) | Create demo users and listings on an empty database |
| `RESET_DEMO` | `false` | Local development only: wipe the embedded database and reseed it |

Back up `JWT_SECRET` and `TEZGAH_KEYS` separately from the database. Without the keys, a database
backup can't be decrypted. Losing the JWT secret only signs everyone out.

## Photos: disk or S3 / R2

By default photos are written to `DATA_DIR` and served by the server under `/media/...`. For more
than one server, or to put a CDN in front, store them in an S3-compatible bucket:

| Variable | Cloudflare R2 | AWS S3 |
|---|---|---|
| `MEDIA_S3_ENDPOINT` | `https://<account-id>.r2.cloudflarestorage.com` | `https://s3.<region>.amazonaws.com` |
| `MEDIA_S3_REGION` | `auto` | the bucket's region, e.g. `eu-central-1` |
| `MEDIA_S3_BUCKET` | bucket name | bucket name |
| `MEDIA_S3_ACCESS_KEY`, `MEDIA_S3_SECRET_KEY` | an R2 API token with *Object Read & Write* on that bucket only | an IAM user limited to `s3:PutObject` and `s3:DeleteObject` on the bucket |
| `MEDIA_PUBLIC_URL` | the bucket's public URL or custom domain | the CloudFront or bucket URL |

- Requests are signed with AWS Signature V4 and use path-style URLs, so the same settings work for
  S3, R2, SeaweedFS and MinIO.
- Object keys are random and never reused, so uploads are stored with
  `Cache-Control: public, max-age=31536000, immutable` and a CDN can cache them forever.
- Deleting a listing queues the deletion of its photos in the outbox; a missing object counts as
  deleted.
- To try it locally: `docker compose --profile s3 up`, create the bucket once
  (`docker compose --profile s3 exec seaweedfs sh -c 'echo "s3.bucket.create -name photos" | weed shell'`)
  and use the SeaweedFS values in `.env.example`.

## Monitoring and logs

**Metrics.** With `METRICS_TOKEN` set (16+ characters), `GET /metrics` serves Prometheus metrics to
requests that send `Authorization: Bearer <token>`. Without the token the route answers 404.

```yaml
# prometheus.yml
scrape_configs:
  - job_name: tezgah
    metrics_path: /metrics
    authorization: { credentials: "<METRICS_TOKEN>" }
    static_configs: [{ targets: ["tezgah:8080"] }]
```

Besides the JVM, HTTP (`ktor_http_server_requests_seconds_*`, labelled by route) and connection
pool (`hikaricp_*`) metrics, the server reports:

| Gauge | Meaning | Worth alerting on |
|---|---|---|
| `tezgah_outbox_pending` | Side effects waiting to run (photo deletion, pushes, purges) | keeps growing for 15 minutes |
| `tezgah_outbox_failing` | Outbox jobs that failed at least once | above 0 for 15 minutes |
| `tezgah_reports_open` | Reports nobody has handled | above your review capacity |
| `tezgah_takedowns_open` | Takedown requests not yet decided | above 0 for 24 hours (see below) |
| `tezgah_listings_active` | Listings shown in the feed | a sudden drop |

**Logs.** The container image logs one JSON object per line (logback `JsonEncoder`, selected with
`-Dlogback.configurationFile=logback-json.xml`), ready for Loki, Elastic or a cloud log service.
Development runs keep the readable text format. Every request carries a call id, returned in the
`X-Request-Id` header, so a user's error report can be matched to the log line.

## Backups and the restore drill

The `backup` service in `compose.yaml` runs [`deploy/backup.sh`](../deploy/backup.sh) once a day:

- `pg_dump` in custom format, compressed, then checked with `pg_restore --list`. A dump that can't
  be read is never kept as if it were good.
- A `.sha256` checksum next to each dump, and dumps older than `BACKUP_KEEP_DAYS` (default 14) are
  removed.
- Copy the `backups` volume off the machine (restic, rclone, a provider snapshot). A backup on the
  same disk as the database is not a backup.

[`deploy/restore-drill.sh`](../deploy/restore-drill.sh) proves the newest dump restores. It checks
the checksum, loads the dump into a scratch database next to the live one, compares the schema
version and row counts, prints how long it took and drops the copy. Run it monthly and after schema
changes:

```bash
docker compose run --rm backup /scripts/restore-drill.sh
```

Emails, phone numbers and messages are encrypted inside the dump; listings and display names are
not. Treat dumps as personal data: encrypt them where they are stored and keep them only as long as
`BACKUP_KEEP_DAYS`.

## Push notifications

The server sends new-message notifications through Firebase Cloud Messaging (HTTP v1 API).

1. Create a Firebase project and, under *Project settings → Service accounts*, generate a private
   key. Mount the JSON file into the container (a Docker secret works) and point
   `FIREBASE_SERVICE_ACCOUNT_FILE` at it. Never commit it: `.gitignore` excludes `*service-account*.json`.
2. Without the file, the server writes each notification to the log instead of sending it.

How it behaves:

- A notification carries no message text: the title is the sender's display name and the body
  names the listing. The conversation id is the notification tag, so a burst of messages replaces
  one notification instead of stacking.
- The push is queued in the outbox inside the same transaction as the message. It is skipped when
  the recipient has the app open (a live WebSocket), and at most one is pending per conversation
  and recipient.
- A push that could not go out within 10 minutes is dropped rather than delivered late.
- Tokens belong to a session: signing out, revoking a device or deleting the account stops pushes
  to it. Tokens FCM reports as unregistered are deleted.

## Firebase in the app

The app uses Firebase for push, crash reports, usage statistics and remote settings. All of it
is configured by `app/google-services.json` from the Firebase console (*Project settings → Your
apps → Android*, package `io.github.mstfmert.tezgah`). The file is kept out of the repository; a
build without it has none of these and works as before, which is how CI builds and tests.

1. Put `google-services.json` in `app/` and build. The Google Services and Crashlytics Gradle
   plugins are applied only when the file is there.
2. Use the same Firebase project for the server's `FIREBASE_SERVICE_ACCOUNT_FILE`, so the tokens
   the app registers are ones the server can send to.

- **Push.** After sign-in, and whenever FCM gives the app a new token, the app sends it to
  `PUT /api/v1/me/push-token` for the current session. When the app is in the background Android
  shows the server's notification on the `messages` channel; a tap opens that conversation. While
  the app is open, `TezgahMessagingService` shows it, tagged by conversation like the server's.
- **Crash reports and usage statistics need consent.** Both are disabled in the manifest. On first
  launch the app asks once (*Allow* and *Don't allow* weigh the same), and *Privacy and data* has a
  switch for each. Until someone allows them, Crashlytics keeps nothing and Analytics collects
  nothing; withdrawing deletes unsent reports and resets the analytics data on the device.
  Advertising storage and the advertising ID are never used (the `AD_ID` permission is removed).
  Usage statistics are screen views only (the route name), never what is on the screen.
- **Remote Config.** `saved_search_check_hours` (default 3, 1–24) sets how often saved searches are
  checked, and `in_app_review_enabled` (default true) can pause the Play rating prompt. Values are
  fetched at start and used from the next start; the defaults are in `RemoteFlags`.

The notification channels (`messages`, `saved_searches`) and the Android 13+ permission prompt
work with or without Firebase: the app asks when someone saves a search, and alerts for new
listings in saved searches come from a WorkManager job.

## Shared listing links (App Links)

Sharing a listing sends `https://<server>/listing/<id>`. The server answers it with a small page
(title, price, district and the first photo, also as Open Graph tags for chat-app previews; never
the seller) and Android opens the link in the app when it is installed.

1. Set `PUBLIC_URL` to the address people reach the server at, so the page's links and image
   are absolute.
2. Set `ANDROID_CERT_SHA256` to the SHA-256 fingerprint of the app signing key. With Play App
   Signing that is the key Google holds: *Play Console → Setup → App signing*. Add the upload
   key's fingerprint too if you test signed builds outside Play. The server publishes them at
   `/.well-known/assetlinks.json`.
3. The app claims the host of the API address it was built with (`-Ptezgah.apiUrl`), so build the
   release with the same `https://` address. Check the result on a device with
   `adb shell pm get-app-links io.github.mstfmert.tezgah`: the domain should be `verified`.

Listings under review, removed or deleted answer 404 with a short page.

## Phone verification and SMS

People can add a mobile number to their account (shown to others only as a "Phone verified" badge)
and then sign in with an SMS code. Codes expire after five minutes and lock after five wrong
guesses. Each number can get one code a minute and five an hour. Sign-in answers the same whether
or not a number has an account. Numbers are stored encrypted, with a keyed hash for lookup.

- **SMS provider.** Sending goes through the `SmsSender` interface
  (`server/.../auth/PhoneSecurity.kt`). The only implementation today is `LogSmsSender`, which
  writes the code to the server log (with the number masked) so it can be tried locally.
  **Before enabling phone verification in production, plug in a real provider** (for example
  Netgsm or İleti Merkezi) and pass it to `Services(sms = ...)`. Otherwise codes end up in the
  logs and nobody receives them.
- **Device integrity (Play Integrity).** Before sending a code the app asks Google Play for a
  standard integrity token bound to a SHA-256 hash of the number, and sends it in
  `X-Integrity-Token`. The server has Google decode it (`PlayIntegrityCheck`) and accepts it only
  when it names this package and this number, is under five minutes old, comes from a build Play
  recognizes and from a device that meets device (or strong) integrity. If Google can't be reached
  the request is refused, since the check is there to protect the SMS budget. To turn it on:
  1. In Play Console, *Release → App integrity*, link a Google Cloud project and enable the
     Play Integrity API in it.
  2. Build the app with `-Ptezgah.cloudProjectNumber=<project number>`. Without it the app sends
     no token.
  3. Create a service account in that project, give it access to the app in Play Console, and
     point `PLAY_INTEGRITY_SERVICE_ACCOUNT_FILE` at its JSON key. Without it the check is off and
     rate limits alone protect the SMS budget.

  Emulators, rooted phones and sideloaded builds fail the check by design, so turn it on only for
  the Play release and keep development servers without the key.

## Certificate pinning

Release builds can pin the API host to the public keys of its TLS certificate, so a certificate
signed by any other key is refused even when the device trusts its CA (a user-installed proxy CA,
for example). Pass the pins when building:

```bash
./gradlew :app:bundleRelease -Ptezgah.apiUrl=https://api.example.com \
  -Ptezgah.certPins=sha256/<live key>=,sha256/<backup key>=
```

The build refuses a single pin: if that key had to be replaced, every installed copy would stop
connecting until people updated. Pin the live key and a backup key kept offline (or the
intermediate CA's key), and put the new key in a release well before rotating. Get a key's pin with

```bash
openssl s_client -connect api.example.com:443 -servername api.example.com </dev/null \
  | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der \
  | openssl dgst -sha256 -binary | base64
```

Without pins, or for a plain `http://` development server, nothing is pinned.

## Moderation

Moderators are ordinary accounts with the `moderator` role. List their emails in
`MODERATOR_EMAILS`; the role is granted when the server starts (and when the account is created
later). The role is checked against the database on every admin request, so removing it takes
effect immediately.

The moderation page is at **`/admin`** on the server. It signs in with the moderator's normal
account, keeps the token only in the tab's session storage, and is served with a strict Content
Security Policy and `X-Frame-Options: DENY`.

- **Reports.** Reports are grouped by what was reported (a listing, a user or one message), with
  how many different people reported it. Actions: *Dismiss*, *Remove listing*, or *Suspend user*
  (a note is required). For a reported message, only that message is decrypted for the moderator,
  never the rest of the conversation. A listing reported by three different people is hidden from
  the feed until someone decides.
- **Suspension.** Signs the user out on every device, hides their active listings and blocks
  sign-in (with a clear "account suspended" error, shown only after a correct password). Lifting
  the suspension restores listings that have no open reports. Moderators can't suspend each other.
- **Audit log.** Every moderator decision is written to `moderation_log` with who, what, when and
  the note, and shown on the *Log* tab.

## Content takedown requests (Law 5651)

Anyone, without an account, can ask for content to be removed with the form at
**`/legal/takedown`** (linked from the privacy notice). The requester gets a reference like
`TD-1A2B3C4D`. If the request contains a listing link, it is attached to that listing.

- The requester's name and contact details are stored encrypted. The form has a honeypot field and
  a rate limit against spam.
- Requests appear on the *Takedown requests* tab of `/admin`, oldest first, and are flagged once
  they are more than 24 hours old. Decide them within that time.
- Actions: *Remove listing*, *Handled* (dealt with some other way) or *Reject* (a note is
  required). Every decision goes to the audit log.

## Releasing

Push a tag such as `v1.2.0`. [`.github/workflows/release.yml`](../.github/workflows/release.yml)
then:

1. runs every test (shared, server and all Android modules);
2. builds and pushes the server image to GitHub Container Registry, tagged with the version and
   `latest`;
3. builds the Android App Bundle with `versionCode` = the workflow run number and `versionName` =
   the tag, signed when the signing secrets exist;
4. creates a GitHub release with the bundle attached.

Repository settings (*Settings → Secrets and variables → Actions*):

| Name | Kind | Purpose |
|---|---|---|
| `ANDROID_KEYSTORE_BASE64` | secret | The upload keystore, base64-encoded |
| `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` | secrets | Keystore password, key alias and key password |
| `TEZGAH_API_URL` | variable | The production API address built into the app (`https://...`) |

A signed bundle must be given an `https://` API address, or the build stops. Uploading it to Play's
internal testing track, the store texts and graphics, and the Play Console declarations are in
[`docs/play-store`](play-store/README.md).

Without the keystore secrets, the bundle is built unsigned. The keystore is written to the
runner's temporary folder for the build and deleted afterwards. Locally the same signing
configuration comes from the `TEZGAH_KEYSTORE*` environment variables; nothing is read from files in
the repository.

**Baseline profile.** The app ships with a baseline profile in
`app/src/release/generated/baselineProfiles`. Regenerate it after large UI changes, with an API 33+
emulator or device connected and the dev server running so the feed has listings:

```bash
./gradlew :app:generateBaselineProfile
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest   # compare start-up with and without it
```

## Known gaps

Things a production launch still needs, roughly in order:

- A real SMS provider, before phone verification is offered to the public.
- After a suspension, an access token that was already issued keeps working until it expires
  (up to 15 minutes). Sessions are revoked at once, so it can't be refreshed.
- Expired SMS codes and decided takedown requests are kept indefinitely; they should be purged on a
  schedule (codes after a day, takedown contact details after the legal retention period).
- A Firebase project for the release (`google-services.json`), and tracing on the server (for example
  OpenTelemetry).
