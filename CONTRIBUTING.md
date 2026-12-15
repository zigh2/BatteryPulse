# Contributing

Thanks for helping improve BatteryPulse! A few simple rules keep the project tidy.

## Getting started
1. Install Android Studio (Ladybug or newer) and JDK 17.
2. Fork and clone the repository, then open it in Android Studio.
3. Run the unit tests and build: `gradle testDebugUnitTest assembleRelease` (JDK 17, Android SDK 35, Gradle 8.9 or newer).
   The Gradle wrapper script is not committed: run `gradle wrapper --gradle-version 8.9` once if you want `./gradlew`.

## Guidelines
1. **Open an issue first** for anything bigger than a small fix, so we can agree on the approach.
2. **Statistics belong in `Analytics.kt`** and need a unit test. Keep that file free of Android classes.
3. **Strings:** every user-visible text goes into both `values/strings.xml` and `values-ar/strings.xml`. CI fails when a string exists in only one of them.
4. **No network access.** The app deliberately declares no `INTERNET` permission; pull requests adding one will not be accepted.
5. **Dependencies:** the project deliberately uses only AndroidX / Compose. Please do not add libraries without discussing it.
6. **Changelog:** add a line under `## [Unreleased]` in `CHANGELOG.md`.
7. **Commits:** short imperative subject (`Add charger comparison`), details in the body.

## What CI checks
Every push to `main` and every pull request runs:
- unit tests, the minified release build and an Android lint report (the lint step reports but does not fail the run yet);
- a repository hygiene check: required files exist (including `VERSION`), `VERSION` is valid and has a section in `CHANGELOG.md`, Gradle reads the version from it, English and Arabic strings match, the manifest has no `INTERNET` permission, no placeholder owner such as `OWNER` is left in the docs, no signing or secret files are tracked (except the public convenience key described in the README), and relative links in Markdown files point to existing files.

## Releases
Releases are built by the **Release** workflow, see [`incoming/README.md`](incoming/README.md). Maintainers change `VERSION` and add the matching section to `CHANGELOG.md`.

## Reporting bugs
Use the issue templates. Reports of device-specific problems (current not shown, logger killed by the vendor skin, ...) are very welcome.
Please include the phone model, Android version and, if possible, a CSV export.
