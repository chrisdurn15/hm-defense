# Playing the remake on your iPhone (TestFlight)

The game is built on GitHub's Mac servers and sent to **TestFlight**, Apple's app for installing your own test
builds. It is for your own phone only: the workflow never submits anything to the App Store (WeMade owns the
assets).

You need no Mac. You need a paid **Apple Developer Program** membership (developer.apple.com/programs).

## One-time setup

### 1. Make an App Store Connect API key

This lets GitHub talk to Apple for you (make the signing certificate, upload builds).

1. Go to appstoreconnect.apple.com → **Users and Access** → **Integrations** → **App Store Connect API** →
   **Team Keys**.
2. Press **+**, name it `GitHub`, access **Admin**, then **Generate**.
3. Note the **Issuer ID** (above the list) and the key's **Key ID**.
4. Press **Download API Key**. You get a file `AuthKey_XXXXXXXXXX.p8`. Apple lets you download it **only once**:
   keep it somewhere safe.

### 2. Give GitHub the secrets

On github.com/chrisdurn15/hm-defense → **Settings** → **Secrets and variables** → **Actions** →
**New repository secret**. Add these four (name exactly as written):

| Name | Value |
| --- | --- |
| `ASC_KEY_ID` | the Key ID |
| `ASC_ISSUER_ID` | the Issuer ID |
| `ASC_KEY_P8` | open the `.p8` file in Notepad/TextEdit and paste **all** of its text |
| `IOS_SIGNING_PASSWORD` | a long random password you make up (30+ characters, e.g. from a password manager). Keep a copy. |

Secrets are hidden: nobody (not even you) can read them back on GitHub, and they never appear in the logs.

`IOS_SIGNING_PASSWORD` protects the signing certificate. The first run creates the certificate and saves it in the
repo as `ios/signing/distribution.p12.enc`, encrypted with that password, so later runs reuse it. If you ever lose
the password, delete that file and the next run makes a new certificate.

### 3. Run the workflow once (registers the app's ID)

github.com/chrisdurn15/hm-defense → **Actions** → **iPhone (TestFlight)** → **Run workflow** (branch `main`)
→ **Run workflow**.

This first run registers the app's bundle ID `io.github.chrisdurn15.hmdefense` with Apple, then **stops on purpose**
with "App Store Connect has no app with the bundle ID…". That is expected.

### 4. Create the app record in App Store Connect

appstoreconnect.apple.com → **Apps** → **+** → **New App**:

- Platform: **iOS**
- Name: anything not already taken on the App Store, e.g. `HMD Remake (personal)`. It is only shown in App Store
  Connect and TestFlight; on the phone the icon is labelled "Heavy MACH".
- Primary language: English
- Bundle ID: pick **io.github.chrisdurn15.hmdefense**
- SKU: anything, e.g. `hmd-remake`
- User access: Full Access

Leave everything else (screenshots, description, pricing) empty: TestFlight does not need it, and the app is never
submitted for review.

## Every build

1. **Actions** → **iPhone (TestFlight)** → **Run workflow** → **Run workflow**. It takes about 15–30 minutes.
2. When it is green, Apple processes the build (5–30 more minutes; you get an email).
3. The first time only: in App Store Connect → your app → **TestFlight** → **Internal Testing** → **+**, make a
   group, and add yourself (your Apple account's email).
4. On the iPhone, install **TestFlight** from the App Store, sign in with the same Apple account, and install
   the game from there. New builds show up in TestFlight; tap **Update**.

TestFlight builds expire after 90 days; run the workflow again for a fresh one.

## If it fails

Open the failed run, click the red step, and read the last lines. Common ones:

- "The GitHub secret … is missing": a secret's name is misspelled, or it was not added.
- "Could not decrypt ios/signing/distribution.p12.enc": `IOS_SIGNING_PASSWORD` was changed.
- "App Store Connect API … failed (403)": the API key needs **Admin** access.
- A certificate limit error: Apple allows only a few distribution certificates. Revoke unused ones at
  developer.apple.com → Certificates, IDs & Profiles → Certificates.

## How it works (for a future Claude chat)

- `ios/` is the libGDX iOS backend on MobiVM 2.3.27 (`ios/build.gradle`, `robovm.xml`, `Info.plist.xml`,
  `IOSLauncher.java`, `IOSDialogs.java`). It is only included in the build with `-Pios` (`settings.gradle`) and
  needs Java 17 + Gradle 7.6, so the desktop build (Java 11, Gradle 6.7 wrapper) is untouched.
- `.github/workflows/ios.yml`: macOS 15 (Intel) runner, Xcode 26, `gradle -Pios :ios:createIPA`, then
  `xcrun altool --upload-app`. Pushes to `units-spawn` that touch `ios/` or `core/` run an unsigned build only.
- `ios/signing/asc.py`: App Store Connect API (certificate, bundle ID, a fresh App Store profile each run).
- Build number = the workflow's run number; version = 1.0.3 (`ios/robovm.properties`).
- iPhone only (`UIDeviceFamily` 1), portrait, status bar hidden, like the original.
