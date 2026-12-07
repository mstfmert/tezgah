# Google Play: internal testing

Everything needed to put Tezgah on Play's **internal testing** track (up to 100 testers chosen by
email, available within minutes, no full review). The store texts and graphics here are ready to
paste and upload; the steps below are the ones only the account owner can do in Play Console.

| File | Use |
|---|---|
| [`listing-tr-TR.md`](listing-tr-TR.md) | App name, short and full description, release notes in Turkish (the default language) |
| [`listing-en-US.md`](listing-en-US.md) | The same in English, added as a translation |
| [`graphics/icon-512.png`](graphics/icon-512.png) | App icon, 512 × 512 |
| [`graphics/feature-graphic-1024x500.png`](graphics/feature-graphic-1024x500.png) | Feature graphic, 1024 × 500, no transparency |
| [`phone-screenshots/`](phone-screenshots) | Six phone screenshots, 1080 × 2160 (Play allows at most 2:1) |

## 1. Once, before the first upload

1. **A server testers can reach.** Release builds only talk HTTPS, so deploy the backend first
   ([Deploying](../operations.md#deploying)) and note its address, for example
   `https://api.example.com`. A signed bundle without `-Ptezgah.apiUrl=https://...` is refused by the
   build.
2. **An upload key.** Create it on your own machine, outside the repository, and keep a backup: Play
   needs the same upload key for every later version (it can be reset through Play support, but that
   takes days). `keytool` asks for the passwords; choose them yourself.

   ```bash
   keytool -genkeypair -v -keystore ~/keys/tezgah-upload.jks -alias upload \
     -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Tezgah"
   ```

3. **Firebase (optional).** Put the `google-services.json` from the Firebase console in `app/`. It is
   ignored by git. Without it the app works, with push notifications, crash reports and Remote
   Config off.
4. **The app in Play Console.** *Create app*: name "Tezgah", default language Turkish, App, Free.
   Leave **Play App Signing** on (the default): Google keeps the app signing key and your key only
   signs uploads.

## 2. Build the bundle

Locally, with the signing values in the environment (never in a file in the repository):

```bash
export TEZGAH_KEYSTORE=~/keys/tezgah-upload.jks
export TEZGAH_KEY_ALIAS=upload
export TEZGAH_KEYSTORE_PASSWORD=...   # typed by you
export TEZGAH_KEY_PASSWORD=...
./gradlew :app:bundleRelease \
  -Ptezgah.apiUrl=https://api.example.com \
  -Ptezgah.versionCode=1 -Ptezgah.versionName=1.0.0
# -> app/build/outputs/bundle/release/app-release.aab
```

Every upload needs a higher `versionCode`. Alternatively push a tag such as `v1.0.0` and let
[the release workflow](../operations.md#releasing) build it with the repository's signing secrets and
the `TEZGAH_API_URL` variable; the signed bundle is attached to the GitHub release.

Add `-Ptezgah.cloudProjectNumber=...` once Play Integrity is linked (step 4); until then the app sends
no integrity tokens, so leave `PLAY_INTEGRITY_SERVICE_ACCOUNT_FILE` unset on the server.

## 3. Play Console: the internal testing release

1. *Test and release → Testing → Internal testing → Testers*: create an email list and add the
   testers' Google accounts.
2. *Create new release*: upload the `.aab`, paste the release notes from both listing files, save,
   review and **roll out**.
3. Send testers the opt-in link shown on the *Testers* tab. After accepting, they install Tezgah from
   Play like any app.

Play asks for these declarations under *Policy and programs → App content* before the first
rollout. The answers come from this repository:

| Declaration | Answer |
|---|---|
| Privacy policy | `https://<server>/legal/privacy` (the KVKK notice the server serves) |
| App access | Sign-in is needed for selling and chat: create a test account on the deployed server and give its email and password here. Never reuse the local demo accounts. |
| Ads | No ads |
| Content rating | Questionnaire: users can interact and share content (chat, listings with photos); no violence, gambling or other sensitive content |
| Target audience | 18 and over |
| Data safety | [`data-safety.md`](../data-safety.md#google-play-data-safety-answers) has the answers |
| Account deletion | `https://<server>/account/delete` (works without the app) |
| Government app, financial features, health, news | No / none |

## 4. After the first upload

- **App Links.** *Test and release → Setup → App signing* shows the app signing key's SHA-256
  fingerprint. Add it to the server's `ANDROID_CERT_SHA256` ([Shared listing links](../operations.md#shared-listing-links-app-links)),
  or shared links open in the browser instead of the app.
- **Play Integrity.** *Test and release → App integrity*: link a Google Cloud project, then build with
  its number as `-Ptezgah.cloudProjectNumber` and configure the server
  ([Play Integrity](../operations.md#phone-verification-and-sms)).
- **Phone verification.** SMS codes are only written to the server log until a real SMS provider is
  connected, so tell testers to sign up with email.

## Store listing

*Grow users → Store presence → Main store listing*: paste the texts from
[`listing-tr-TR.md`](listing-tr-TR.md), upload the icon, the feature graphic and the six screenshots,
then add English under *Manage translations* from [`listing-en-US.md`](listing-en-US.md). Category:
*Shopping*. The listing only becomes public with a production release; internal testers see it
through the opt-in link.

The screenshots are the repository's [`docs/screenshots`](../screenshots) cut to 2:1 (`ffmpeg -i in.png
-vf crop=1080:2160:0:150 out.png`). They show the English interface; Turkish ones can replace them
for the Turkish listing.

The icon and feature graphic are drawn from the launcher icon's vector paths in
[`graphics/src`](graphics/src). To render them again with Chrome:

```bash
chrome --headless=new --hide-scrollbars --force-device-scale-factor=1 --window-size=512,512 \
  --screenshot=icon.png docs/play-store/graphics/src/icon.html
chrome --headless=new --hide-scrollbars --force-device-scale-factor=1 --window-size=1024,500 \
  --screenshot=feature.png docs/play-store/graphics/src/feature.html
ffmpeg -i feature.png -pix_fmt rgb24 docs/play-store/graphics/feature-graphic-1024x500.png   # no alpha
```
