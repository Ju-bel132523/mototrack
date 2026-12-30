# MotoTrack 1.1.0 — Fuel Management MVP

Android GPS odometer, Gojek work-session tracker, and fuel expense estimator.

## Vehicle defaults
- Honda Supra X 125 FI, 2018
- Pertalite
- Fuel price: Rp10,000/liter
- Odometer starts at 0 km
- Fuel efficiency is intentionally unset until the owner measures it.

## Features
- GPS speedometer and trip recording.
- Manual Start Work / Finish Work session.
- Work-session distance, duration, income entry.
- Estimated fuel cost and net after fuel once km/L is configured.
- Fuel purchase history (liters, amount paid, full-tank flag).
- Private trip history and cumulative odometer.
- Local-only data; no account/server required.

## Build from GitHub on Android
Push the complete repository to `main`, open Actions, run "Build MotoTrack APK", then download `MotoTrack-debug-apk`.

## Important calculation notes
- Work distance is measured by GPS while Work mode is active.
- Fuel consumption is estimated as work distance / configured km per liter.
- Estimated fuel cost = estimated liters × configured fuel price.
- Actual fuel purchases are recorded separately. A purchase amount is not treated as fuel consumed on that date.
- Net after fuel = entered Gojek income − estimated fuel cost. It is not full profit: maintenance, oil, depreciation, mobile data, and other costs are excluded.
- Do not enter a guessed km/L as measured efficiency. Use a full-to-full measurement first.

## Known MVP limitations
- Data is stored locally in SharedPreferences/JSON, not Room yet.
- The active GPS service does not yet fully restore its in-memory distance counter after an operating-system process kill or device restart.
- No route map, CSV export, or cloud backup.
- Test GPS filtering and screen-off behavior before relying on daily totals.
