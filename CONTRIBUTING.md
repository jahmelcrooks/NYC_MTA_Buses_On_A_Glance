# Contributing

Thanks for helping! This is a small, standalone Wear OS app, and it should stay easy to read.

## Getting started
1. Get a free MTA Bus Time API key: https://register.developer.obanyc.com/
2. Put it in `local.properties` (git-ignored): `mta.api.key=YOUR_KEY`
3. Open the project in Android Studio and run the `app` configuration on a Wear OS emulator or watch.

## Before you open a pull request
- `./gradlew testDebugUnitTest assembleDebug` passes.
- Code is formatted: `ktlint --format "app/src/**/*.kt"` ([ktlint 1.5.0](https://github.com/pinterest/ktlint)).
  CI checks this, with the rules in `.editorconfig` (Kotlin official style: 4 spaces, 120 columns).
- New logic has a unit test. Keep logic in plain Kotlin functions (no Android types) so it can be
  tested on the JVM; screens and services should only call them.
- Never commit an API key, keystore or `local.properties`.

## Style
- Small functions with clear names beat comments. Add a comment when the *why* isn't obvious
  (an MTA quirk, a battery trade-off, a Wear OS rule).
- Parse MTA data tolerantly: unexpected JSON must give "no data", never a crash.
- Every network call needs a timeout. The watch is often offline or on slow Bluetooth.

See [ARCHITECTURE.md](ARCHITECTURE.md) for how the pieces fit together.
