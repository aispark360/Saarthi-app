# Bairwa Matrimony - Android app (Step 1: Google sign-in)

Kotlin + Jetpack Compose + Supabase. This step delivers: Google sign-in/sign-up,
session persistence, English/Hindi switch, and routing by profile status.
The chat-style onboarding is the next step (a placeholder welcome screen shows the
Google name + email we captured).

> Placeholder names: package `com.bairwamatrimony.app`, app name "Bairwa Matrimony".
> Change them BEFORE registering the Android OAuth client (see "Renaming" below).

## 1. One-time setup

### A. Supabase
1. Create a free project, then run `schema.sql` and then `seed_gotras.sql` in the SQL Editor.
   (`seed_gotras.sql` is generated from `data/bairwa_gotras.json` by `python3 tools/gen_gotra_seed.py`;
   edit the JSON, regenerate, and re-run - it upserts by id.)
2. Settings > API: copy the **Project URL** and the **anon public** key.

### B. Google Cloud (console.cloud.google.com)
1. Create a project > **OAuth consent screen**: External, app name, support email.
   (While status is "Testing", only added test users can sign in. Publish before launch.)
2. Credentials > Create credentials > **OAuth client ID > Web application**.
   Copy the **Client ID** and **Client secret**. (This is the ID the app uses.)
3. Credentials > Create credentials > **OAuth client ID > Android**.
   - Package name: `com.bairwamatrimony.app` (must match `applicationId`)
   - SHA-1: your debug key, get it with:
     `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`
     (Windows: `%USERPROFILE%\.android\debug.keystore`)
   - Later add the SHA-1 of your release key AND of **Play App Signing** (Play Console >
     App integrity), or sign-in will fail in the store build.
   The app never references this Android client ID; its existence authorises package+SHA-1.

### C. Connect Supabase to Google
Supabase > Authentication > Providers > **Google**: enable, paste the **Web** Client ID and secret.
(Leave "Skip nonce check" OFF - the app sends a proper nonce.)

### D. Local config
Copy `local.properties.example` to `local.properties` and fill in the three values.
Android Studio adds `sdk.dir` to that file automatically.

## 2. Run
Open this folder in Android Studio (it downloads Gradle by itself) > Sync > Run on a
phone or emulator **with Google Play services and a Google account signed in**.

Expected result: tap "Continue with Google" > account sheet > you land on
"Welcome, <your name>" with your email. Kill and reopen the app: you stay signed in.
The English/Hindi button (top right) switches language instantly.

## 3. Troubleshooting (watch Logcat, filter tag `SignIn`)
| Symptom | Likely cause |
|---|---|
| "isn't set up correctly" + `GetCredentialException` in Logcat | Android OAuth client missing/wrong package or SHA-1; or `GOOGLE_WEB_CLIENT_ID` is the Android ID instead of Web ID |
| Same message + `RestException` | Google provider not enabled in Supabase, or wrong Web client ID/secret there |
| "No Google account found" | Device/emulator has no Google account (use a Google Play system image) |
| "Setup needed" screen | `local.properties` missing/empty - rebuild after filling it in |
| Works in debug, fails from Play | Add Play App Signing SHA-1 to the Android OAuth client |

## 4. Renaming package / app name
1. Change `namespace` and `applicationId` in `app/build.gradle.kts`.
2. In Android Studio: right-click the package folder > Refactor > Rename (updates directories and imports).
3. App name: `res/values/strings.xml` (`app_name`) and `res/values-hi/strings.xml`.
4. Register the Android OAuth client with the FINAL package name.

## 5. Notes
- Library versions are pinned to a matched set (Kotlin 2.1.10, supabase-kt 3.1.3, Ktor 3.1.1).
  Newer releases exist; upgrade Kotlin, Ktor and supabase-kt together, later.
- Play Store requires a recent target API level; `targetSdk` will be bumped before release.
- Replace the sign-in button with Google's official branded button before publishing.
