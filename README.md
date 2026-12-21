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

```sh
./gradlew deploy          # tests, builds and sends a release to Google Play's internal test
./gradlew deploy -Pdry    # only checks it could
```

A release's version code is the minutes since 2026 began, so it never needs raising. From the internal
test, promote it in Play Console.

It's signed with the upload key named in `keystore.properties`, kept out of the repo:

```properties
storeFile=/path/to/parfait-upload.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

And sent as a Google Cloud service account allowed to release to testing tracks, whose JSON key is
`play-service-account.json` beside the upload key (or `playKey=/path/to/key.json` above).
