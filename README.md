<div align="center">

# BatteryPulse · نبض البطارية

**A battery logbook for Android. It records the exact date and time of every 1 % your battery gains or loses, when charging starts and stops, when it hits 100 %, and when the screen turns on and off, then turns the data into charts, statistics and PDF reports.**

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![No internet](https://img.shields.io/badge/internet-not%20required-blue)
![License](https://img.shields.io/badge/license-MIT-blue)
[![CI](https://github.com/zigh2/BatteryPulse/actions/workflows/ci.yml/badge.svg)](https://github.com/zigh2/BatteryPulse/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/zigh2/BatteryPulse)](https://github.com/zigh2/BatteryPulse/releases/latest)

**English** · [العربية](README.ar.md)

</div>

---

## Features

| | |
|---|---|
| **Per-percent log** | One row for every 1 % step with date, time (to the second), level, change, charger type, temperature, voltage, current and screen state. |
| **Time per 1 %** | How long every single percent took, with average / median / fastest / slowest, by level band (0–19 / 20–79 / 80–100), with screen on and off, and a **charging curve** (minutes per 1 % by level). |
| **Charge sessions** | Start and stop time, start and end level, time to reach 100 %, charger type (AC / USB / wireless), average and peak current, energy moved. |
| **Discharge sessions** | Same data while on battery, plus how long the screen was on. |
| **Screen tracking** | Every screen on / off with the battery level at that moment; total, daily average and longest use. |
| **Charging speed** | %/hour and mA per session, per charger type, fastest session, average time to 100 %, average power and an estimate of a 0 to 100 % charge. |
| **Discharge speed** | %/hour overall, **with screen on** and **with screen off**, the drain in mA and watts, and the estimated life of a full battery in each case. |
| **Standby drain** | Battery lost while the screen stayed off for an hour or more (nights, idle), plus the worst period, the quickest way to spot a rogue app. |
| **Charger comparison** | Speed, current and power per charger type (AC / USB / wireless) and the average time from 80 % to 100 %. |
| **Battery health** | Capacity measured from the charge counter (over long charges) with its range and a confidence level, its trend over the weeks and the time until 80 % health, compared with the design capacity; equivalent full cycles, and the OS-reported health / cycle count where the phone provides it. The design capacity can be typed in as a number. |
| **App usage** | The *Apps* tab shows screen time per app, how often and how long each was opened, daily and hour-of-day charts, unlocks and screen-on counts, a detail page per app and a CSV export, plus an **estimate of the battery each app used**. It needs the optional *Usage access* permission (unrelated to the device-administrator role). |
| **Battery rating** | A 0–100 score with a grade, built from capacity health, time spent hot, time held at 100 % on the charger, deep discharges and cycle wear, with advice for the weakest factors. |
| **Live dashboard** | Animated gauge, time to full or to empty, current, power, voltage, temperature, health status and a 24-hour chart with charging periods shaded. |
| **Reports** | 24 h / 7 d / 30 d / all-time statistics with level, charging-speed, daily-discharge, daily-screen-time and temperature charts. |
| **Export** | Multi-page **PDF report** (KPIs, charts, tables), **XLSX** (summary, events, sessions, daily), and CSV for events and sessions. Backup and restore of the whole database. |
| **Widget and tile** | Home-screen widget and a Quick Settings tile with level, state and time left. |
| **Weekly report** | A PDF report notification every 7 days (optional). |
| **Gaps** | Periods with no data are shaded grey and the line is not drawn across them. |
| **Alerts** | Fully charged, custom charge limit (e.g. 80 %), low battery and high temperature. |
| **Always on** | A setup checklist on the start page shows what is not allowed yet (notifications first) and fixes it in one tap. Several safety nets restart tracking if the system or a phone-maker cleaner stops it. |
| **Private** | No internet permission, no ads, no analytics. Everything stays on the phone. The only sensitive permission is the optional *Usage access* for the Apps tab. |
| **Look** | Material 3, light / dark / system, optional Material You colours, English and Arabic (RTL) with an in-app language switch. |
| **Light** | No third-party libraries besides AndroidX / Compose. Hand-written XLSX writer, native PDF. |

## Install

Download the APK from the **[latest release](https://github.com/zigh2/BatteryPulse/releases/latest)** and install it on Android 8.0 or newer.
Each release has a single file named `BatteryPulse-v<version>.apk` (the current version is on the *Latest release* badge above), and its SHA-256 is in the release notes. Older versions are on the
[Releases](https://github.com/zigh2/BatteryPulse/releases) page.

> **Tip:** when the start page shows *Setup needed*, open the checklist and allow **notifications** and **unrestricted
> battery use**. On Xiaomi, Huawei, Oppo, Vivo, Samsung and similar phones also enable *Autostart* and lock the app in
> recents, otherwise the phone maker's cleaner may stop the logger and leave gaps.

## Keeping the logger running

Android and some phone makers stop background apps. BatteryPulse protects tracking in layers, and the *Setup* checklist
(start page and *Settings → Open setup checklist*) shows the state of each one:

1. **Foreground service** with a notification, restarted by the system when it stops (`START_STICKY`).
2. **Restart alarm** every ~10 minutes and a **periodic background job** (about every 15 minutes, kept across reboots):
   when tracking should be on but no heartbeat was written for 3 minutes, they start it again.
3. **Swipe-away recovery:** removing the app from the recent apps schedules an immediate restart.
4. **Start after reboot** and after an app update (can be switched off in Settings).
5. **Unrestricted battery use** (Android's battery optimisation exemption). Without it Android 12 and newer refuse to
   start a foreground service from the background, so layers 2 and 3 can only help when it is granted.
6. **Phone maker screens:** a shortcut to the Autostart / app-launch screen of Xiaomi, Huawei, Honor, Oppo, Realme,
   OnePlus, Vivo, Samsung, Asus, Meizu, Tecno, Infinix and itel (it cannot be detected, so you confirm it yourself).
7. **Optional device administrator.** It requests no policies and gives the app no control over the phone. Android then
   disables *Force stop* and *Uninstall* for BatteryPulse until you remove the role (from the checklist or from
   *Settings → Security → Device admin apps*). It does not stop a phone maker's own cleaner, so it is a complement,
   not a replacement for the items above.

No accessibility or notification-listener tricks are used: they would also keep the app alive, but only by asking for access
to everything on the screen or in your notifications, which a private battery logger does not need.

## How the numbers are produced

- **Level steps** come from the system battery broadcast, so an event is written the moment Android reports a new percent. Timestamps are device time.
- **Charging speed** is measured from plug-in until the battery reaches 100 %, so the slow trickle at the end does not drag the average down.
- **Screen on / off drain** classifies each 1 % step by how much of it the screen was on; steps that mix both states are ignored so the two rates stay honest.
- **Capacity and health** use the charge counter (µAh) over sessions that moved at least 20 %. Of the latest 20 measurements, those far from the median are dropped and bigger sessions count more; the result comes with its range and a confidence level. If the phone has no charge counter, a rougher estimate from current × time is used and marked as such. Health is the capacity divided by the design capacity, which the app reads from the system or which you can type in (*Settings → Design capacity*, or *Edit* in Reports). It needs a few long charges before it shows.
- **Battery rating** is a weighted score of up to five factors over the last 30 days: capacity health (50 %), time at 40 °C or more (20 %), time held at 100 % on the charger (10 %), discharges down to 5 % (10 %) and cycle wear (10 %). Factors without data are left out and the rest rescaled. It is an estimate, not a lab measurement.
- **Time remaining** uses the speed of the last few 1 % steps.
- Current readings depend on the phone. Some vendors report no current at all; the app then simply shows a dash.

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for details.

## Releases

Releases are built by GitHub Actions; the details are in [`incoming/README.md`](incoming/README.md). In short: when a new version in
the [`VERSION`](VERSION) file reaches `main` (a normal push or a sync), the workflow runs the unit tests, builds the minified release
APK and publishes a Release with `BatteryPulse-v<version>.apk`, the notes from [`CHANGELOG.md`](CHANGELOG.md) and the SHA-256.
A release can also be started by hand from the *Actions* tab, or by dropping a project zip into `incoming/`.
If the version already has a release, nothing happens. `scripts/pack.sh` makes a project zip (`dist/BatteryPulse-v<VERSION>.zip`).

## Signing

The repo ships `app/batterypulse.keystore` (password `batterypulse`) so that every build is signed with the **same**
key and new APKs install over old ones. It is a public convenience key, **not a secret**: anyone can sign an APK with it, so treat
the APK on the Releases page as the only official build. To use your own private key, add the repository secrets described in
[`incoming/README.md`](incoming/README.md#signing).

## Build locally

```bash
gradle testDebugUnitTest        # unit tests
gradle assembleRelease          # Gradle 8.9+, JDK 17, Android SDK 35
```

The Gradle wrapper script is not committed: use an installed Gradle 8.9 or newer, or run `gradle wrapper --gradle-version 8.9` once.

## Project layout

```
app/src/main/java/com/batterypulse/app
 ├─ monitor/   MonitorService (foreground), BatteryReader, MonitorState, BootReceiver,
 │              KeepAlive (watchdog alarm and job), Setup, Oem, UsageCollector
 ├─ data/      Store (SQLite), Models, Analytics, Health (capacity and rating), AppUsage, Settings, Fmt
 ├─ export/    Exporter: CSV, XLSX and PDF writers
 └─ ui/        Jetpack Compose: Dashboard, History, Reports, Apps, Settings, Setup
```

## Contributing and security

Issues and pull requests are welcome, see [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md).
To report a vulnerability, see [SECURITY.md](SECURITY.md).

## License

MIT, see [LICENSE](LICENSE).
