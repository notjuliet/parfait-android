# parfait for Android

A native Bluesky app for Android, based on [parfait.social](https://parfait.social). It's written in Kotlin
with Jetpack Compose and Material 3.

## Install

You can install it with [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/notjuliet/parfait-android)
or download the [latest APK](https://github.com/notjuliet/parfait-android/releases/latest). It requires Android 11 or later.

## Development

`kit` talks to Bluesky; `app` is the app built on it.

Needs Android Studio 2026.2 or later. The commands below use its bundled JDK.

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"

./gradlew :kit:test                    # on the Mac, no emulator
PARFAIT_LIVE=1 ./gradlew :kit:test     # also against Bluesky itself (reads only)
./gradlew :app:installDebug            # onto an emulator or a phone
```

The icons in `ui/Icons.kt` are generated from the iOS app. When the iOS icons change, regenerate them:

```sh
python3 tools/icons.py ../parfait-ios/Parfait/Assets.xcassets/Icons app/src/main/kotlin/social/parfait/android/ui/Icons.kt
```

### Notifications

Notifications are sent by [parfait-push](https://tangled.org/juliet.paris/parfait-push) through
[UnifiedPush](https://unifiedpush.org), to the user's chosen distributor app or to Google Play
services through UnifiedPush's embedded FCM distributor. No Firebase project is needed. To test them in a debug
build against parfait-push running on the Mac (started with `bun start`):

```sh
adb reverse tcp:2470 tcp:2470
./gradlew :app:installDebug -PpushServer=http://localhost:2470
```

## Releasing

```sh
./gradlew deploy          # tests, builds and sends a release to Google Play's closed test, then puts it on GitHub
./gradlew deploy -Pdry    # only checks it could
./gradlew sendToPlay      # Google Play alone
./gradlew putOnGitHub     # GitHub alone, with what Google Play has
```

A release's version code is the number of minutes since 2026 began, so you never have to bump it by hand. Google reviews
each release before testers get it. On GitHub it's available immediately for [Obtainium](https://obtainium.imranr.dev) users, and the APK
there is the one Google signed, so users can switch between Google Play and GitHub. Push your commits first, since each release is tagged
with the commit it's built from.

Releases are signed with the upload key in `keystore.properties`, kept out of the repo:

```properties
storeFile=/path/to/parfait-upload.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

Uploads to Google Play use a Google Cloud service account with permission to release to testing tracks. Its
JSON key is read from `play-service-account.json` in the same folder as the upload key, or from `playKey=/path/to/key.json` in
`keystore.properties`.

GitHub releases use an access token scoped to this repository (Contents: read and write), stored in `github-token`
in the same folder as the upload key. Automatic protection must be off in Play Console (App integrity). If it's on, the APK
Google signs only runs when installed from Google Play, so the release isn't published to GitHub.
