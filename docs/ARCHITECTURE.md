# Architecture

```
MonitorService (foreground, specialUse)
 ├─ BatteryReader   one reading: level, plug, status, health, temperature, voltage, current, charge counter
 ├─ Store (SQLite)  events (the log) + sessions (charge / discharge periods)
 ├─ MonitorState    in-process live status (StateFlow) for the UI
 └─ Notification    level, state, time remaining, Stop action; separate high-priority alert channel

Analytics (pure Kotlin, unit-tested)
 └─ builds a Report from events + sessions: speeds, screen split, health, daily stats, chart points

UI (Jetpack Compose, Material 3)
 ├─ Dashboard   live state + last 24 hours
 ├─ History     events and sessions with filters
 ├─ Reports     statistics, charts, export
 └─ Settings    alerts, theme, language, data, backup
```

## Data

`events` has one row per fact: `LEVEL` (a 1 % step), `PLUGGED`, `UNPLUGGED`, `FULL` (100 % reached while charging),
`SCREEN_ON`, `SCREEN_OFF`, `START`, `STOP`. Every row also stores the battery state at that moment (level, previous level,
charging flag, charger type, temperature in 0.1 °C, voltage, current, charge counter, screen state, session id).

`sessions` has one row per continuous charging or discharging period: start / end time and level, charger type, time 100 %
was reached, accumulated screen-on time, charge counter at start and end, peak temperature, and a running sum of current
readings for the average.

## Service

The service registers `ACTION_BATTERY_CHANGED` and screen on / off receivers at runtime (the system does not deliver them
to manifest receivers). All database work runs on one single-thread executor so ordering is preserved.
A one-minute tick refreshes the notification and the heartbeat time.

A session changes when the charging state changes. A new `LEVEL` row is written only when the percent actually changes.
Reaching 100 % while a charger is connected writes one `FULL` row per session.

**Keeping it alive.** `KeepAlive` arms an inexact alarm (about every 10 minutes) and a persisted periodic job (about every
15 minutes). Both call `KeepAlive.check`, which starts the service again when monitoring should be on and the service is not
running or has written no heartbeat for 3 minutes. Android 12+ only allows starting a foreground service from the
background for apps excluded from battery optimisation, so every start goes through `KeepAlive.tryStart`, which never
throws. `onTaskRemoved` schedules a quick restart, `BootReceiver` re-arms after a reboot or an update (or disarms when
*resume on boot* is off), and a deliberate stop disarms everything. `Setup.kt` reads what is allowed (notifications,
battery optimisation, background restriction, device-admin role, the maker's autostart flag) for the checklist screen;
`Oem.kt` opens the maker-specific screens; `KeepAliveAdmin` is the optional policy-free device-admin role.

**Restarts.** If the process or the phone was down, the session that is still open is closed at the last heartbeat and a
`STOP` row is written there, so gaps are never counted as charging, discharging or screen time.

## App usage

`UsageCollector` reads Android's usage events (needs the user-granted *Usage access*; the system only keeps about a week)
every 15 minutes from the service tick and the watchdog, and on opening the Apps tab. `AppUsage.buildSpans` turns them into
foreground *spans* (an app that is still open at the end of a read is carried over to the next one, so nothing is counted
twice) and counts unlock and screen-on moments. Spans and marks live in the tables `app_spans` and `usage_marks` (database
version 3) and are pruned with the same retention as the battery events.

`AppUsage.report` clips the spans to the chosen window, joins stretches of one app less than 5 s apart (one *opening*),
splits them at midnight and hour boundaries and gives per-app, per-day and per-hour numbers. `AppUsage.attributeDrain`
shares each discharge step (1 %) between the apps that were on the screen during it and the idle time, weighting a minute
with an app open by the screen-on / screen-off drain ratio of the same period (2 to 30, 8 when unknown). It is an estimate
and cannot see background work.

## Statistics

- **Speed** of a session is the percent moved divided by the time it took. A charging session stops counting at 100 %.
- **Screen split.** Each 1 % discharge step is classified as screen-on if the screen was on for at least 90 % of it and
  screen-off if it was on for at most 10 %. Mixed steps are ignored.
- **Capacity.** For sessions that moved at least 20 %, capacity = charge-counter change / percent moved. `Health.estimateCapacity`
  takes the latest 20 values, drops those further than max(3 x MAD, 5 %) from the median and averages the rest weighted by the
  percent each session moved. The result carries its range, the number of values and a confidence level (2 = five or more
  values within 10 %, 1 = three or more within 20 %). With no charge counter it falls back to current x time (discharge or
  charge sessions of at least 30 %), capped at confidence 1. Health = capacity / design capacity.
- **Capacity trend.** A least-squares line through the weekly capacity points (needs four points over three weeks) gives the
  percent lost per month and the months until 80 % of the design capacity.
- **Rating.** `Health.rating` combines capacity health (50), heat (20), time held at 100 % on the charger (10), deep
  discharges (10) and cycle wear (10) over the last 30 days; factors with no data are dropped and the rest rescaled.
  Heat is the time at 40 / 45 °C taken from consecutive events (gaps over 6 hours are skipped).
- **Cycles.** Equivalent cycles = total discharged percent / 100. If the OS reports a cycle count (Android 14+), that is shown instead.
- **Time remaining** extrapolates the speed of the last six 1 % steps of the current session.

## Time per 1 %

A `LEVEL` row stores `step_ms`: the time since the previous level change of the same session. The first step of every
session (after plug / unplug or a restart) is partial and stored as -1, so it is never averaged. A jump of 2 % counts as
two steps of half the time (`perPctMs`). Statistics: average, median, fastest, slowest, by level band and as a charging curve.

## Gaps and standby

A `STOP` row followed by a later row is a gap (tracking was off). Charts break the line there and shade it grey.
Standby drain only uses screen-off periods of at least one hour inside a discharge session: percent lost between the
screen turning off and on again, divided by the hours.

## Widget, tile, weekly report

`BatteryWidget` is refreshed by the service on every level change. `BatteryTile` reads the current state when the panel
opens. Once every 7 days the service builds a PDF with `ReportBuilder` + `Exporter` and posts a notification; the last four
reports stay in `files/reports/`.

## Exports

CSV, XLSX (hand-written OOXML in a zip) and PDF (`android.graphics.pdf`) are written without third-party libraries.
The PDF draws its own charts on the page canvas.

## Known limits

- Current (mA) and the charge counter are optional on Android and some vendors report nothing or odd units. The app handles
  missing values and shows a dash.
- Android may stop background apps aggressively on some phones. Use the battery-optimisation shortcut in Settings.
