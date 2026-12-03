# CallCanvas

<img alt="CallCanvas icon" src="graphics/icon.webp" width="120" />

CallCanvas is an Android phone app where you design how each incoming call looks. It aims to be a dependable
everyday dialer first, with a visual editor for incoming call screens that you can assign to individual contacts.

Status: early development. Calling, contacts, favourites and call history work as in Fossify Phone. The design editor
is not built yet. See [`PROJECT_STATUS.md`](PROJECT_STATUS.md).

## Building

Requirements: JDK 17 and the Android SDK (compile SDK 36).

```bash
./gradlew assembleFossDebug                 # debug APK in app/build/outputs/apk/foss/debug
./gradlew connectedFossDebugAndroidTest     # instrumented tests on a connected device
```

Fossify Commons is built from source in [`third_party/fossify-commons`](third_party/fossify-commons) as a Gradle
composite build.

## Credits and licence

CallCanvas is based on [Fossify Phone](https://github.com/FossifyOrg/Phone), which continues
[Simple Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) by Simple Mobile Tools. Thanks to their authors
and contributors. The changes made for CallCanvas are listed in [`NOTICE.md`](NOTICE.md).

CallCanvas is licensed under the [GNU General Public License v3.0](LICENSE). The Goeist font is licensed under the
SIL Open Font License 1.1, see [`third_party/goeist-font`](third_party/goeist-font).
