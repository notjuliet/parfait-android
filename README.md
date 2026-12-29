# parfait for Android

A native Bluesky app for Android, based on [parfait.social](https://parfait.social). In Kotlin and
Jetpack Compose, with Material 3.

## Install

With [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/notjuliet/parfait-android),
or the [latest APK](https://github.com/notjuliet/parfait-android/releases/latest). Android 11 or later.

## Development

`kit` talks to Bluesky; `app` is the app built on it.

Needs Android Studio 2026.2 or later, whose JDK builds the project.

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"

./gradlew :kit:test                    # on the Mac, no emulator
PARFAIT_LIVE=1 ./gradlew :kit:test     # also against Bluesky itself (reads only)
./gradlew :app:installDebug            # onto an emulator or a phone
```

The icons in `ui/Icons.kt` are made from the iOS app's. After those change:

```sh
python3 tools/icons.py ../parfait-ios/Parfait/Assets.xcassets/Icons app/src/main/kotlin/social/parfait/android/ui/Icons.kt
```

### Notifications

They're pushed by [parfait-push](https://tangled.org/juliet.paris/parfait-push), through
[UnifiedPush](https://unifiedpush.org): a phone's own choice of app for it, or Google Play services, with no
Firebase project. To try them against one running on the Mac (`bun start` there), in a debug build:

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

A release's version code is the minutes since 2026 began, so it never needs raising. Google looks it over
before testers get it. On GitHub it's there at once, for [Obtainium](https://obtainium.imranr.dev): the APK Google
signed, so a phone can go from one to the other. Push first: a release is tagged with the commit it's from.

It's signed with the upload key named in `keystore.properties`, kept out of the repo:

```properties
storeFile=/path/to/parfait-upload.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

And sent as a Google Cloud service account allowed to release to testing tracks, whose JSON key is
`play-service-account.json` beside the upload key (or `playKey=/path/to/key.json` above).

GitHub takes it with an access token for that repository alone (Contents: read and write), in `github-token`
beside the upload key. Automatic protection has to be off in Play Console (App integrity), or the APK only
opens where Play installed it; one like that isn't put there.
