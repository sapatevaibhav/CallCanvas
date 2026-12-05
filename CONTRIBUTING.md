# Contributing to CallCanvas

Thank you for helping improve CallCanvas!

## Reporting Issues
* Open an issue at [github.com/sapatevaibhav/CallCanvas/issues](https://github.com/sapatevaibhav/CallCanvas/issues), email directly via **About → Report an issue** in the app, or write to `contact@ekaai.tech` (include app version, device model, Android version, and steps to reproduce).
* Repository & project home: [CallCanvas on GitHub](https://github.com/sapatevaibhav/CallCanvas) · [ekaai.tech](https://ekaai.tech)

## Contributing Code
1. Build and verify locally before submitting changes:
   ```bash
   ./gradlew :app:testFossDebugUnitTest :app:detekt :app:lintFossDebug
   ```
2. Keep inherited dialer code under `org.fossify.phone.*` minimal and well-commented; place new CallCanvas functionality under `com.ekaai.callcanvas.*`.
3. Never commit `keystore.properties`, `.jks`/`.keystore` files, or secrets.
4. Preserve GPL-3.0 licence headers and attribution to Fossify Phone / Fossify Commons / Simple Dialer. See [`NOTICE.md`](NOTICE.md).
