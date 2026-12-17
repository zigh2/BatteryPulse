# Changelog

All notable changes are listed here. The newest version is on top.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Release notes on GitHub are taken from the section matching the version.

## [Unreleased]

## [0.05]

### Added
- **Apps tab: app usage tracking.** Screen time per app, how many times and how long each app was opened, daily and hour-of-day charts, unlocks and screen-on counts, a period chooser (today, 7 days, 30 days, everything stored), a detail page per app, and a CSV export. History is kept in the app's own database, so it lasts longer than the week Android remembers. It needs the optional *Usage access* permission, which can be granted from the Apps tab or the setup checklist; nothing leaves the phone.
- **Estimated battery use per app.** Each 1 % of battery lost is shared between the apps that were on the screen at that time and the idle time, with screen time counting several times more than idle time. It is an estimate and cannot see background work.
- Settings for the feature on the Apps tab: switch tracking off and delete the stored app usage.

### Changed
- The database is now at version 3 (two new tables). Existing data and old backups are kept and upgraded automatically.
- Tapping a tab while the setup page is open now leaves the setup page.
- Documentation no longer shows a concrete or placeholder version number where it could be mistaken for the current one; the *Latest release* badge shows it.

## [0.04]

### Added
- **Typed battery capacity.** The design capacity (mAh) can be entered as a number in *Settings* and with *Edit* in the Reports health card, with a hint of what the phone reports and an *Auto* option.
- **Battery rating.** A 0-100 score with a grade and the five factors behind it (capacity health, heat, time held at 100 % on the charger, deep discharges, cycle wear), with advice for the weakest ones. Shown on the dashboard, in Reports, in the PDF and in the XLSX summary.
- **Better capacity measurement.** Outliers are dropped, bigger sessions count more, and the result shows its range, the number of measurements and a confidence level. Phones without a charge counter get a rougher estimate from current x time, marked as such.
- **Wear trend.** Capacity lost per month and the time until 80 % health, once there is enough history.
- **More statistics.** Charge and discharge speed in mA, average power in watts, estimated 0 to 100 % charge time, time held at 100 % on the charger, time at 40 / 45 degrees C or more and deep discharges (5 % or less).
- **Setup checklist** on the start page and in *Settings*. A red card shows when something needed for reliable tracking is missing (notifications first, then unrestricted battery use and the maker's autostart screen), with one-tap fixes, the tracking status and a restart button. It opens by itself once after the first start.
- **Keep-alive layers:** a restart alarm and a persisted periodic job that start tracking again when it stopped, a quick restart when the app is swiped away, and shortcuts to the Autostart screens of common phone makers.
- **Optional device administrator** role (no policies) that makes Android disable *Force stop* and *Uninstall* for the app until it is removed.

### Changed
- The capacity estimate uses a weighted, outlier-resistant average instead of the plain median.
- After a reboot with *resume on boot* switched off, the restart alarm and job are removed so they do not start tracking anyway.

## [0.03]

Maintenance release: build, release process and documentation. The app's features are unchanged.

### Added
- Releases start by themselves when new project files reach `main` with a version that has no release yet (for example synced with GitHub Zip Sync), and can be started by hand from the Actions tab. Dropping a zip into `incoming/` still works. If the version already has a release, nothing happens.
- Repository hygiene check in CI: required files, a valid `VERSION` with a matching changelog section, English and Arabic strings in step, no network permission, no stray secrets, working relative links in the Markdown files.
- Separate Arabic README, security policy, code of conduct, issue forms and a contributing guide that describes what CI checks.
- `.editorconfig` and `.gitattributes`.

### Changed
- `versionCode` now follows the version (`0.03` gives `300`) instead of the workflow run number, so it always grows with the version. Install the new APK over the old one as usual: the signing key is unchanged.
- CI and releases always test, then build the minified release APK. The release has one APK named with the version and the SHA-256 in the notes.
- Workflows are now `ci.yml` and `release.yml` (before: `build.yml` and `incoming.yml`), with concurrency control, timeouts and explicit permissions, on current versions of the GitHub actions.
- Dependabot no longer proposes Kotlin, Android Gradle Plugin and Compose BOM jumps; these are upgraded by hand, together, with a real build.
- README: fixed the broken features table row, removed the empty screenshots section and updated the release instructions.

## [0.02]

### Added
- **Time per 1 %**: every 1 % step now stores how long it took. Shown in the history, with average, median, fastest and slowest, by level band (0–19, 20–79, 80–100), with screen on / off, and as a charging curve (minutes per 1 % by level). Included in PDF, XLSX and CSV.
- Average time from 80 % to 100 %.
- Charger comparison: sessions, speed, current and power per charger type.
- Standby drain: battery lost while the screen stayed off for an hour or more, with the worst period.
- Measured capacity trend over time (weekly).
- Gaps: periods with no data are shaded grey in charts and the line is no longer drawn across them; total missing time is shown.
- Home-screen widget and Quick Settings tile.
- Weekly PDF report notification (can be turned off in Settings).

### Changed
- Database upgraded to version 2 (adds the step duration column); existing data is kept.

## [0.01]

### Added
- Foreground logger that records every 1 % battery step, charger connect / disconnect, reaching 100 %, screen on / off and tracking start / stop, each with temperature, voltage, current and charger type.
- Charge and discharge sessions with duration, level range, speed (%/h), average current, energy moved, screen-on time and peak temperature.
- Live dashboard: gauge, time to full / empty, current, power, voltage, temperature, health, 24-hour level chart with charging shaded.
- Reports for 24 h / 7 d / 30 d / all time: charging speed (also per charger type), discharge speed with screen on and off, estimated battery life, battery health and cycles, screen time, temperature, and daily charts.
- Export: PDF report with charts and tables, XLSX, CSV (events and sessions). Backup and restore of the database.
- Alerts: fully charged, charge limit, low battery, high temperature.
- English and Arabic (RTL), light / dark / Material You themes, resume after reboot.
- Unit tests for the statistics code and a GitHub workflow that tests, builds and publishes releases from `incoming/`.
