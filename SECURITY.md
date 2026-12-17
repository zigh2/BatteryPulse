# Security policy

## Supported versions
Only the latest release receives fixes.

## Reporting a vulnerability
Please **do not** open a public issue. Use GitHub's private vulnerability reporting
(Security tab -> "Report a vulnerability", or [open a private report](https://github.com/zigh2/BatteryPulse/security/advisories/new)) and include steps to reproduce.
You can expect an initial response within 7 days.

## Scope notes
BatteryPulse keeps all its data on the phone and declares no network permission. The optional *Usage access* permission only lets
it read which app was on the screen and when; that data stays in the app's own database and is never sent anywhere.
The signing key in `app/batterypulse.keystore` is a public convenience key (see [README](README.md#signing)); it is not a secret and is not a vulnerability report.
