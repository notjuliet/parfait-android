# parfait for Android

A native Bluesky app for Android, based on [parfait.social](https://parfait.social). In Kotlin and
Jetpack Compose, with Material 3.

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

## Releasing

Raise `versionCode` in `app/build.gradle.kts`, run `./gradlew :kit:test :app:bundleRelease`, and
upload `app/build/outputs/bundle/release/app-release.aab` in Play Console.

It's signed with the upload key named in `keystore.properties`, kept out of the repo:

```properties
storeFile=/path/to/parfait-upload.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

Signing in only works for builds signed with a certificate listed in parfait.social's
`assetlinks.json` (in the web app's `worker/index.ts`). A debug build from another computer needs
that computer's SHA-256 fingerprint added there:

```sh
keytool -list -v -keystore ~/.android/debug.keystore -storepass android -alias androiddebugkey
```
