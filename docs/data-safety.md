# Data safety

What Tezgah stores, where, and for how long. It also has the answers for the Google Play
*Data safety* form. The user-facing text is the privacy notice the server serves at
`/legal/privacy` (Turkish, KVKK). Keep this page, that notice and the Play form in step: when one
changes, update the others.

## What is stored

| Data | Where | Protection | Who can see it | Kept until |
|---|---|---|---|---|
| Email address | Server database | Encrypted (AES-256-GCM) plus a keyed hash for sign-in lookup | Only the account owner | Account deletion (immediately) |
| Display name | Server database | Plain text | Everyone (shown on listings and in chats) | Account deletion |
| Password | Server database | bcrypt hash only | Nobody | Account deletion |
| Mobile number (optional) | Server database | Encrypted plus a keyed hash | Nobody; others only see a "Phone verified" badge | Removed by the user, or account deletion |
| SMS codes | Server database | Hash only; expire after 5 minutes | Nobody | Not purged yet (see [known gaps](operations.md#known-gaps)) |
| Listings: title, description, price, category, attributes, city and district | Server database | Plain text | Everyone | Deleted by the user, or account deletion |
| Listing photos | Disk or S3 bucket | EXIF (location, camera) removed on upload; random file names | Everyone | Listing or account deletion |
| Messages | Server database | Encrypted with a per-conversation key (AES-256-GCM) | The two people in the conversation; a moderator sees only a message that was reported | 180 days after the sender's account is deleted, then the text is erased |
| Offers | Server database | Plain amounts | The two people in the conversation | With the conversation |
| Favorites, saved searches | Server database | Plain text | Only the account owner | Account deletion |
| Sessions (device name, last used) | Server database | Refresh tokens stored as hashes | The account owner, on the *Sessions* screen | 60 days without use, sign-out, or account deletion |
| Push token | Server database | Tied to one session | Nobody | Sign-out, device revoked, account deletion, or FCM reports it invalid |
| Blocks and reports | Server database | Plain text | Moderators | Kept for abuse handling |
| Takedown requests | Server database | Requester's name and contact encrypted | Moderators | Not purged yet (see [known gaps](operations.md#known-gaps)) |
| Moderation log | Server database | Plain text | Moderators | Kept as the audit record |
| IP address | Server memory only | Not written to the database or the request log | Nobody | Rate-limit window (minutes) |
| Recently viewed listings | Device only (DataStore) | Never sent to the server; cleared when another account signs in | The device user | Sign-out or another account |
| Sign-in tokens | Device only | Encrypted with an Android Keystore key (Tink) | The app | Sign-out |
| Feed and chat cache | Device only (Room) | App-private storage, excluded from backups | The app | Replaced as the app syncs; cleared on sign-out |
| Diagnostics choices (usage statistics, crash reports) | Device only (DataStore) | Never sent | The device user | Changed in *Privacy and data*, or the app is uninstalled |
| Crash reports, usage statistics (only with consent) | Google Firebase (Crashlytics, Analytics) | Pseudonymous: a Firebase installation ID, no account, messages or listings | Tezgah's developers in the Firebase console | Crashlytics 90 days; Analytics per the console setting (2 months) |

**Not collected:** national ID numbers, precise or approximate device location (city and district
are typed by the seller), contacts, advertising ID; analytics and crash reports only after the person allows them. The app asks
for no runtime permissions besides network access and, on Android 13+, notifications; photos are picked with the system photo picker, which
needs no storage permission.

## Encryption

- **In transit.** Release builds only connect over HTTPS (`network_security_config` forbids
  cleartext). Development builds may use plain HTTP to the emulator host only.
- **At rest.** Email addresses, phone numbers, messages and takedown contact details are encrypted
  in the application before they reach the database (AES-256-GCM with keys from `TEZGAH_KEYS`), so
  a leaked database dump doesn't expose them. Keys can be rotated: new data uses the first key,
  older data stays readable while its key is listed.
- **Messages are not end-to-end encrypted.** The server holds the keys, which is what allows a
  reported message to be checked by a moderator. The design keeps that access narrow: one reported
  message is decrypted, never the whole conversation, and every moderator decision is logged.

## Deletion and export

- **Delete:** in the app (*Profile → Privacy and data → Delete account*) or, without the app, on the web
  at `/account/delete` (needed for the Play listing). Deletion is immediate for the account,
  sessions, favorites, saved searches, push tokens and phone number; listings are taken down and
  their photos queued for deletion. Message texts are erased 180 days later.
- **Export:** *Profile → Privacy and data → Download my data* calls `POST /api/v1/me/export` and saves one
  JSON file with everything stored about the account, messages decrypted. This covers the KVKK
  right of access (article 11).

Database backups keep deleted data until they age out (`BACKUP_KEEP_DAYS`, 14 days by default).

## Google Play Data safety answers

**Does the app collect or share any of the required user data types?** Yes, it collects data.
It does not share data with third parties. Hosting, storage, SMS, push, crash-reporting and analytics providers process data
on Tezgah's behalf, which Play does not count as sharing.

**Is all user data encrypted in transit?** Yes.

**Can users request that their data be deleted?** Yes, in the app and at `/account/delete`.

| Play category | Data type | Collected | Required or optional | Purposes |
|---|---|---|---|---|
| Personal info | Name | Yes | Required | App functionality, account management |
| Personal info | Email address | Yes | Required | App functionality, account management, fraud prevention and security |
| Personal info | Phone number | Yes | Optional | Account management, fraud prevention and security |
| Messages | Other in-app messages | Yes | Optional (only when the user chats) | App functionality |
| Photos and videos | Photos | Yes | Optional (only for sellers) | App functionality |
| App activity | Other user-generated content (listings, offers, reports) | Yes | Optional | App functionality, fraud prevention and security |
| App activity | In-app search history (saved searches only) | Yes | Optional | App functionality |
| Device or other IDs | Device or other IDs (push token, Firebase installation ID) | Yes, in builds with Firebase | Required for push alerts | App functionality |
| App info and performance | Crash logs, Diagnostics | Yes, only with consent | Optional (off until allowed) | App functionality, Analytics |
| App activity | App interactions (screen views) | Yes, only with consent | Optional (off until allowed) | Analytics |

Not collected: location, financial info, health, contacts, calendar, audio, files, web browsing,
advertising ID.

Notes for filling in the form:

- Searches typed into the search box are sent to the server to run the query and are not stored.
  Only searches the user saves are kept.
- The device name on the *Sessions* screen (for example "Pixel 7") is a model name, not an
  identifier. If Play review asks, list it under *Device or other IDs*.
- Play Integrity (when turned on, before an SMS code is sent) is answered by Google Play on the
  device. The token the server receives says only whether the app and the device passed; Tezgah
  doesn't store it. Google documents what its API collects for its own Data safety entry.
- Crash reports (Crashlytics) and usage statistics (Google Analytics for Firebase) are off until the
  person allows them, on first launch or under *Privacy and data*; withdrawing turns them off and
  deletes what was not sent yet. Google processes them for Tezgah; they carry a Firebase
  installation ID, never the account, messages or listings. Analytics keeps its data for the
  retention period set in the Firebase console (set it to 2 months).
- Remote Config downloads settings with the Firebase installation ID; it sends nothing about the
  person.
