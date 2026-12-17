# Releases and the incoming folder

BatteryPulse releases are built by the **Release** workflow ([`release.yml`](../.github/workflows/release.yml)). Every release has
one asset named with the version, `BatteryPulse-v<version>.apk`, and notes taken from [`CHANGELOG.md`](../CHANGELOG.md) followed by the APK's
SHA-256. The published APK is always the minified release build (R8 and resource shrinking).

Download links:
- latest release page: `https://github.com/zigh2/BatteryPulse/releases/latest`
- one version: `https://github.com/zigh2/BatteryPulse/releases/download/v<version>/BatteryPulse-v<version>.apk`

## The version

The version lives in one place, the [`VERSION`](../VERSION) file (for example `1.02`). `app/build.gradle.kts` reads it, and
`versionCode` is `major*10000 + minor*100 + patch` (`1.02` gives `10200`), so minor and patch numbers must be 99 or less.
For every new version:
1. change `VERSION`;
2. add a section `## [<version>]` below `## [Unreleased]` in `CHANGELOG.md`. It becomes the release notes, and CI fails if it is missing.

## Three ways to publish

1. **Sync (normal way).** New project files reach `main` with a version that has no release yet, for example synced by
   GitHub Zip Sync. The workflow starts by itself, runs the unit tests, builds the APK and publishes the release.
   Nothing else to do. If the version already has a release, the run does nothing.
2. **By hand.** Open the *Actions* tab, choose **Release**, press *Run workflow* and leave *zip* empty: the project as it is on
   `main` is built and released. Tick *force* to rebuild and re-upload the APK of a version that is already released.
3. **Zip drop.** Upload `BatteryPulse-v<version>.zip` into this folder on `main`. The workflow replaces the project with the zip
   contents (keeping `.git`, this folder and `.github/workflows/`), builds, commits the new state, deletes the zip and
   publishes. The version is read from the `VERSION` file inside the zip, otherwise from the zip name (`v1.02` or `v1_02`).
   `scripts/pack.sh` makes such a zip.

If the tests or the build fail, **nothing is published**. In the sync case the repository keeps the new files; fix the problem
and sync again with a higher version. In the zip case nothing is committed and the zip stays here.

This folder is kept in the repository so the links to this page work. When the project is synced as a whole zip, this file
must be inside that zip, because a sync makes the repository identical to the zip.

Workflow files change only with a sync or a normal commit: a workflow run cannot change them. GitHub Zip Sync updates them if
its token has the *Workflows* permission.

## Signing

By default every build is signed with the key that ships in the repository, `app/batterypulse.keystore` (password `batterypulse`).
It is a public convenience key: it keeps the signature the same from build to build, so a new APK installs over the old one,
but anyone can sign an APK with it. For a private key add four repository secrets
(*Settings → Secrets and variables → Actions*):

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | the keystore file as one line of text (`base64 -w0 release.jks`) |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | the key alias |
| `KEY_PASSWORD` | the key password (optional, defaults to the keystore password) |

Create the private keystore on your computer, keep it **out of the repository** (`.gitignore` already excludes `*.jks` and `*.keystore`)
and back it up together with its passwords. A build signed with a different key cannot be installed over an older one: the
old app has to be uninstalled first, and its data is lost unless you made a backup with the app's export function.
